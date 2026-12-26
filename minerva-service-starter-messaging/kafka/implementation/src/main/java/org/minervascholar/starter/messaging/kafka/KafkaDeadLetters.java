package org.minervascholar.starter.messaging.kafka;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.serialization.ByteArraySerializer;

final class KafkaDeadLetters {

    static final String REASON_HEADER = "dead-letter-reason";
    static final String TIME_HEADER = "dead-letter-at";
    static final String SOURCE_HEADER = "dead-letter-source";

    // A DLT recebe poucas mensagens, e em uma só partição a ordem por chave se mantém.
    private static final int PARTITIONS = 1;
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    // O limite do Kafka vale para a mensagem comprimida. Na DLT ela tem cabeçalhos a mais e pode ter outra compressão, e
    // uma que não coubesse pararia o consumo.
    private static final int MIN_MESSAGE_LIMIT = 16 * 1024 * 1024;
    private static final String COMPRESSION = "gzip";

    private final KafkaTopics topics;
    private final String sourceTopic;
    private final String deadLetterTopic;
    private final Duration declaredRetention;
    private final KafkaClient<Producer<byte[], byte[]>> producer;

    // O dono do tópico informa a retenção que declarou, porque o servidor ainda pode ter a anterior.
    KafkaDeadLetters(
            KafkaConnection connection,
            Map<String, Object> producerConfig,
            String sourceTopic,
            String deadLetterTopic,
            Duration declaredRetention
    ) {
        this(connection, producer(producerConfig(producerConfig)), sourceTopic, deadLetterTopic, declaredRetention);
    }

    KafkaDeadLetters(
            KafkaConnection connection,
            Supplier<Producer<byte[], byte[]>> producers,
            String sourceTopic,
            String deadLetterTopic,
            Duration declaredRetention
    ) {
        this.topics = new KafkaTopics(connection);
        this.sourceTopic = sourceTopic;
        this.deadLetterTopic = deadLetterTopic;
        this.declaredRetention = declaredRetention;
        this.producer = new KafkaClient<>("dead-letter-producer", producers, Producer::close);
    }

    // Uma leitura por vez, para que as do mesmo tópico não disputem a criação da DLT.
    synchronized boolean prepare() {
        Config source;
        try {
            source = topics.config(sourceTopic);
        } catch (UnknownTopicOrPartitionException missing) {
            return false;
        }
        topics.createOrAdjust(deadLetterTopic, PARTITIONS, configs(source));
        return true;
    }

    void store(ConsumerRecord<byte[], byte[]> message, String reason) {
        Deadline deadline = Deadline.after(TIMEOUT);
        Producer<byte[], byte[]> client = producer.get(deadline);
        try {
            KafkaFutures.await(client.send(new ProducerRecord<>(
                    deadLetterTopic, null, message.key(), message.value(), headers(message, reason)
            )), deadline);
        } catch (RecordTooLargeException | TopicAuthorizationException refusedOnlyThisMessage) {
            // As outras leituras do tópico usam o mesmo produtor, e trocá-lo interromperia as gravações delas.
            throw refusedOnlyThisMessage;
        } catch (KafkaException exception) {
            producer.discard(client);
            throw exception;
        } catch (IllegalStateException closedByAnotherFailure) {
            throw new KafkaException(closedByAnotherFailure);
        }
    }

    void close() {
        producer.close();
    }

    private Map<String, String> configs(Config source) {
        long retention = declaredRetention != null
                ? declaredRetention.toMillis()
                : Long.parseLong(source.get(TopicConfig.RETENTION_MS_CONFIG).value());
        Map<String, String> configs = new HashMap<>(KafkaTopics.configs(retention));
        if (retention < 0) {
            configs.remove(TopicConfig.SEGMENT_MS_CONFIG);
        }
        long limit = 2 * Long.parseLong(source.get(TopicConfig.MAX_MESSAGE_BYTES_CONFIG).value());
        configs.put(
                TopicConfig.MAX_MESSAGE_BYTES_CONFIG,
                Long.toString(Math.clamp(limit, MIN_MESSAGE_LIMIT, Integer.MAX_VALUE))
        );
        return configs;
    }

    private static RecordHeaders headers(ConsumerRecord<byte[], byte[]> message, String reason) {
        RecordHeaders headers = new RecordHeaders(message.headers());
        put(headers, REASON_HEADER, reason);
        put(headers, TIME_HEADER, Instant.now().toString());
        put(headers, SOURCE_HEADER, message.partition() + ":" + message.offset());
        return headers;
    }

    private static void put(RecordHeaders headers, String name, String value) {
        headers.remove(name);
        headers.add(name, value.getBytes(StandardCharsets.UTF_8));
    }

    private static Supplier<Producer<byte[], byte[]>> producer(Map<String, Object> config) {
        return () -> new KafkaProducer<>(config, new ByteArraySerializer(), new ByteArraySerializer());
    }

    private static Map<String, Object> producerConfig(Map<String, Object> config) {
        Map<String, Object> guaranteed = KafkaConnection.withConnectTimeout(config);
        guaranteed.put(ProducerConfig.ACKS_CONFIG, "all");
        guaranteed.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        guaranteed.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);
        guaranteed.put(ProducerConfig.RETRIES_CONFIG, Integer.MAX_VALUE);
        guaranteed.put(ProducerConfig.LINGER_MS_CONFIG, 0);
        int limit = Math.toIntExact(TIMEOUT.toMillis());
        guaranteed.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, limit / 2);
        guaranteed.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, limit / 2);
        guaranteed.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, limit);
        guaranteed.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, COMPRESSION);
        // Quem limita o tamanho é o tópico. Estes dois limites valem para a mensagem ainda sem compressão, e a memória só
        // é usada quando preciso.
        guaranteed.put(ProducerConfig.MAX_REQUEST_SIZE_CONFIG, Integer.MAX_VALUE);
        guaranteed.put(ProducerConfig.BUFFER_MEMORY_CONFIG, (long) Integer.MAX_VALUE);
        return guaranteed;
    }
}
