package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingAutoConfiguration;
import org.minervascholar.starter.messaging.kafka.testing.KafkaMessagingTestServer;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.testcontainers.kafka.KafkaContainer;

final class KafkaTestServer {

    static final String IMAGE = KafkaMessagingTestServer.IMAGE;
    static final String SERVICE = "people";

    // Criação automática ligada, que é o padrão do Kafka, e limite de tamanho, que uma instituição pode definir: o
    // starter precisa se comportar bem mesmo assim.
    private static final KafkaContainer SHARED = new KafkaContainer(IMAGE)
            .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "true")
            .withEnv("KAFKA_LOG_RETENTION_BYTES", "1000000")
            .withEnv("KAFKA_LOG_RETENTION_CHECK_INTERVAL_MS", "500")
            .withEnv("KAFKA_LOG_INITIAL_TASK_DELAY_MS", "500");

    private KafkaTestServer() {
    }

    static synchronized String address() {
        if (!SHARED.isRunning()) {
            SHARED.start();
        }
        return SHARED.getBootstrapServers();
    }

    static ApplicationContextRunner contextRunner(String address) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        KafkaAutoConfiguration.class,
                        ValidationAutoConfiguration.class,
                        MessagingAutoConfiguration.class,
                        KafkaMessagingAutoConfiguration.class
                ))
                .withPropertyValues(
                        "spring.application.name=" + SERVICE,
                        "spring.kafka.bootstrap-servers=" + address
                );
    }

    static ApplicationContextRunner contextRunner() {
        return contextRunner(address());
    }

    static String uniqueName(String entity) {
        return SERVICE + "." + entity + "-" + UUID.randomUUID().toString().substring(0, 8) + ".v1";
    }

    static String eventType(MessageTopic topic, String verb) {
        return topic.name().substring(0, topic.name().lastIndexOf('.') + 1) + verb;
    }

    static Admin admin(String address) {
        return Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, address));
    }

    static boolean exists(Admin admin, String topic) throws Exception {
        return admin.listTopics().names().get().contains(topic);
    }

    static Config config(Admin admin, String topic) throws Exception {
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topic);
        return admin.describeConfigs(List.of(resource)).all().get().get(resource);
    }

    static int partitions(Admin admin, String topic) throws Exception {
        return admin.describeTopics(List.of(topic)).allTopicNames().get().get(topic).partitions().size();
    }

    static List<ConsumerRecord<String, String>> readAll(String address, String topic) {
        try (KafkaConsumer<String, String> consumer = consumer(address)) {
            List<TopicPartition> partitions = assignAll(consumer, topic);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
            List<ConsumerRecord<String, String>> records = new ArrayList<>();
            while (partitions.stream().anyMatch(partition -> consumer.position(partition) < ends.get(partition))) {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
            }
            return records;
        }
    }

    private static final int MAX_TEST_REQUEST_BYTES = 64 * 1024 * 1024;

    static void send(String address, String topic, String key, byte[] body) throws Exception {
        try (KafkaProducer<String, byte[]> producer = new KafkaProducer<>(
                Map.of(
                        "bootstrap.servers", address,
                        "max.request.size", MAX_TEST_REQUEST_BYTES,
                        "buffer.memory", (long) MAX_TEST_REQUEST_BYTES,
                        "compression.type", "gzip"
                ),
                new StringSerializer(),
                new ByteArraySerializer()
        )) {
            producer.send(new ProducerRecord<>(topic, key, body)).get();
        }
    }

    static long firstOffset(String address, String topic) {
        try (KafkaConsumer<String, String> consumer = consumer(address)) {
            return consumer.beginningOffsets(assignAll(consumer, topic)).values().stream().mapToLong(Long::longValue).sum();
        }
    }

    private static List<TopicPartition> assignAll(KafkaConsumer<String, String> consumer, String topic) {
        List<PartitionInfo> infos = consumer.partitionsFor(topic);
        List<TopicPartition> partitions = infos.stream()
                .map(info -> new TopicPartition(topic, info.partition()))
                .toList();
        consumer.assign(partitions);
        consumer.seekToBeginning(partitions);
        return partitions;
    }

    private static KafkaConsumer<String, String> consumer(String address) {
        return new KafkaConsumer<>(
                Map.of("bootstrap.servers", address, "allow.auto.create.topics", false, "enable.auto.commit", false),
                new StringDeserializer(),
                new StringDeserializer()
        );
    }
}
