package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.InterruptException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.messaging.TopicNames;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

// Roda fora da subida e insiste até conseguir, para que o serviço suba mesmo com a mensageria fora do ar.
public class KafkaTopicInitializer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(KafkaTopicInitializer.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Duration RETRY_INTERVAL = Duration.ofSeconds(5);
    // O Kafka apaga blocos inteiros, e um bloco só vence com a mensagem mais nova dele. Blocos curtos em relação à
    // retenção evitam que uma mensagem fique no servidor muito depois do prazo.
    private static final int SEGMENTS_PER_RETENTION = 24;
    // Um limite de tamanho herdado do servidor apagaria mensagens antes do fim da retenção.
    private static final String UNLIMITED = "-1";

    private final KafkaConnection connection;
    private final TopicNames topicNames;
    private final List<TopicDeclaration> declarations;
    private volatile Thread worker;

    public KafkaTopicInitializer(
            KafkaConnection connection,
            TopicNames topicNames,
            List<TopicDeclaration> declarations
    ) {
        this.connection = connection;
        this.topicNames = topicNames;
        this.declarations = declarations;
    }

    @Override
    public void start() {
        if (!declarations.isEmpty()) {
            worker = Thread.ofPlatform().daemon().name("messaging-topics").start(this::initialize);
        }
    }

    @Override
    public void stop() {
        Thread running = worker;
        worker = null;
        if (running != null) {
            running.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return worker != null;
    }

    private void initialize() {
        List<TopicDeclaration> pending = new ArrayList<>(declarations);
        Map<String, Class<?>> reported = new HashMap<>();
        while (!Thread.currentThread().isInterrupted()) {
            pending.removeIf(declaration -> initialized(declaration, reported));
            if (pending.isEmpty() || !waited()) {
                return;
            }
        }
    }

    private boolean initialized(TopicDeclaration declaration, Map<String, Class<?>> reported) {
        String topic = declaration.topic().name();
        try {
            createOrAdjust(declaration);
            log.info("Topic '{}' is ready", topic);
            return true;
        } catch (InterruptException stopping) {
            return false;
        } catch (KafkaException exception) {
            if (reported.put(topic, exception.getClass()) != exception.getClass()) {
                log.warn("Topic '{}' could not be prepared yet. Retrying every {} seconds",
                        topic, RETRY_INTERVAL.toSeconds(), exception);
            }
            return false;
        }
    }

    private static boolean waited() {
        try {
            Thread.sleep(RETRY_INTERVAL);
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void createOrAdjust(TopicDeclaration declaration) {
        String topicName = topicNames.onServer(declaration.topic());
        try {
            adjust(topicName, declaration);
        } catch (UnknownTopicOrPartitionException missing) {
            try {
                create(topicName, declaration);
            } catch (TopicExistsException createdByAnotherInstance) {
                adjust(topicName, declaration);
            }
        }
    }

    private void create(String topicName, TopicDeclaration declaration) {
        NewTopic topic = new NewTopic(topicName, Optional.of(declaration.parallelism()), Optional.empty())
                .configs(configs(declaration));
        ask(admin -> admin.createTopics(List.of(topic)).all());
    }

    private void adjust(String topicName, TopicDeclaration declaration) {
        TopicDescription description = ask(admin ->
                admin.describeTopics(List.of(topicName)).topicNameValues().get(topicName));
        int partitions = description.partitions().size();
        // Mudar as partições levaria chaves existentes para outra partição e quebraria a ordem.
        if (partitions != declaration.parallelism()) {
            log.warn("Topic '{}' has {} partitions and declares a parallelism of {}. The existing partitions were kept",
                    declaration.topic(), partitions, declaration.parallelism());
        }

        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topicName);
        Config current = ask(admin -> admin.describeConfigs(List.of(resource)).values().get(resource));
        List<AlterConfigOp> changes = configs(declaration).entrySet().stream()
                .filter(config -> !config.getValue().equals(current.get(config.getKey()).value()))
                .map(config -> new AlterConfigOp(
                        new ConfigEntry(config.getKey(), config.getValue()), AlterConfigOp.OpType.SET
                ))
                .toList();
        if (!changes.isEmpty()) {
            ask(admin -> admin.incrementalAlterConfigs(Map.of(resource, changes)).all());
        }
    }

    private <T> T ask(Function<Admin, KafkaFuture<T>> question) {
        return connection.ask(Deadline.after(TIMEOUT), question);
    }

    private static Map<String, String> configs(TopicDeclaration declaration) {
        long retention = declaration.retention().toMillis();
        return Map.of(
                TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE,
                TopicConfig.RETENTION_MS_CONFIG, Long.toString(retention),
                TopicConfig.RETENTION_BYTES_CONFIG, UNLIMITED,
                TopicConfig.SEGMENT_MS_CONFIG, Long.toString(Math.max(1, retention / SEGMENTS_PER_RETENTION))
        );
    }
}
