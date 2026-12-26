package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.CooperativeStickyAssignor;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.minervascholar.starter.messaging.MessageConsumer;
import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.MessageProcessor;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingProperties.ConsumerProperties;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

public class KafkaMessageConsumers implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(KafkaMessageConsumers.class);

    // Abaixo do limite padrão do Spring para o encerramento, que é de 30 segundos.
    private static final Duration STOP_LIMIT = Duration.ofSeconds(15);
    private static final Duration CLOSING_LIMIT = Duration.ofSeconds(10);
    private static final Duration DEAD_LETTERS_CHECK_INTERVAL = Duration.ofMinutes(10);
    private static final Duration MAX_POLL_INTERVAL = Duration.ofMinutes(5);

    private final KafkaConnection connection;
    private final Map<String, Object> consumerConfig;
    private final Map<String, Object> producerConfig;
    private final TopicNames topicNames;
    private final TopicDeclarations declarations;
    private final MessageConsumers consumers;
    private final MessageProcessor processor;
    private final Duration stopLimit;
    private final ConsumerProperties properties;
    private List<KafkaDeadLetters> deadLetters = List.of();
    private volatile List<KafkaConsumerWorker> workers = List.of();

    public KafkaMessageConsumers(
            KafkaConnection connection,
            Map<String, Object> consumerConfig,
            Map<String, Object> producerConfig,
            TopicNames topicNames,
            TopicDeclarations declarations,
            MessageConsumers consumers,
            MessageProcessor processor,
            ConsumerProperties properties
    ) {
        this(
                connection,
                consumerConfig,
                producerConfig,
                topicNames,
                declarations,
                consumers,
                processor,
                properties,
                STOP_LIMIT
        );
    }

    KafkaMessageConsumers(
            KafkaConnection connection,
            Map<String, Object> consumerConfig,
            Map<String, Object> producerConfig,
            TopicNames topicNames,
            TopicDeclarations declarations,
            MessageConsumers consumers,
            MessageProcessor processor,
            ConsumerProperties properties,
            Duration stopLimit
    ) {
        this.connection = connection;
        this.consumerConfig = guaranteed(consumerConfig, topicNames.consumerOnServer());
        this.producerConfig = producerConfig;
        this.topicNames = topicNames;
        this.declarations = declarations;
        this.consumers = consumers;
        this.processor = processor;
        this.properties = properties;
        this.stopLimit = stopLimit;
    }

    @Override
    public void start() {
        if (!properties.enabled()) {
            log.info("The consumption is turned off in this instance by minerva.messaging.consumer.enabled");
            return;
        }
        List<KafkaConsumerWorker> starting = new ArrayList<>();
        List<KafkaDeadLetters> opened = new ArrayList<>();
        for (MessageConsumer consumer : consumers.all()) {
            KafkaDeadLetters shared = deadLetters(consumer.topic());
            opened.add(shared);
            for (int reader = 1; reader <= properties.concurrency(); reader++) {
                starting.add(worker(consumer, reader, shared));
            }
        }
        starting.forEach(KafkaConsumerWorker::start);
        deadLetters = opened;
        workers = starting;
    }

    @Override
    public void stop() {
        List<KafkaConsumerWorker> stopping = workers;
        workers = List.of();
        // O prazo é um só para todas as leituras, para o encerramento não crescer com a quantidade delas.
        Deadline handlingLimit = Deadline.after(stopLimit);
        Deadline closingLimit = Deadline.after(stopLimit.plus(CLOSING_LIMIT));
        stopping.forEach(worker -> worker.requestStop(handlingLimit));
        stopping.forEach(worker -> worker.awaitStop(closingLimit));
        deadLetters.forEach(KafkaDeadLetters::close);
        deadLetters = List.of();
    }

    @Override
    public boolean isRunning() {
        return !workers.isEmpty();
    }

    private KafkaDeadLetters deadLetters(MessageTopic topic) {
        return new KafkaDeadLetters(
                connection,
                producerConfig,
                topicNames.onServer(topic),
                topicNames.deadLetterOnServer(topic),
                declaredRetention(topic)
        );
    }

    // As leituras de um tópico são membros comuns do grupo, como as de outra instância.
    private KafkaConsumerWorker worker(MessageConsumer consumer, int reader, KafkaDeadLetters deadLetters) {
        MessageTopic topic = consumer.topic();
        Supplier<Consumer<byte[], byte[]>> clients = () ->
                new KafkaConsumer<>(consumerConfig, new ByteArrayDeserializer(), new ByteArrayDeserializer());
        return new KafkaConsumerWorker(
                topic + "-" + reader,
                consumer,
                topicNames.onServer(topic),
                processor,
                deadLetters,
                clients,
                DEAD_LETTERS_CHECK_INTERVAL,
                rebalanceLimit()
        );
    }

    private Duration declaredRetention(MessageTopic topic) {
        return declarations.all().stream()
                .filter(declaration -> declaration.topic().name().equals(topic.name()))
                .map(TopicDeclaration::retention)
                .findFirst()
                .orElse(null);
    }

    // Depois do intervalo máximo entre consultas, o Kafka tira o consumidor do grupo de qualquer forma.
    private Duration rebalanceLimit() {
        long interval = Long.parseLong(consumerConfig.get(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG).toString());
        return Duration.ofMillis(interval).multipliedBy(4).dividedBy(5);
    }

    private static Map<String, Object> guaranteed(Map<String, Object> config, String consumerName) {
        Map<String, Object> guaranteed = new HashMap<>(KafkaConnection.withConnectTimeout(config));
        guaranteed.put(ConsumerConfig.GROUP_ID_CONFIG, consumerName);
        guaranteed.put(ConsumerConfig.GROUP_PROTOCOL_CONFIG, "classic");
        guaranteed.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        guaranteed.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        guaranteed.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false);
        guaranteed.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 1);
        // Só as partições que mudam de instância param, e as demais continuam.
        guaranteed.put(
                ConsumerConfig.PARTITION_ASSIGNMENT_STRATEGY_CONFIG, List.of(CooperativeStickyAssignor.class.getName())
        );
        // Um identificador fixo, igual em todas as instâncias, faria uma derrubar a outra.
        guaranteed.remove(CommonClientConfigs.GROUP_INSTANCE_ID_CONFIG);
        guaranteed.putIfAbsent(
                ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG, Math.toIntExact(MAX_POLL_INTERVAL.toMillis())
        );
        return guaranteed;
    }
}
