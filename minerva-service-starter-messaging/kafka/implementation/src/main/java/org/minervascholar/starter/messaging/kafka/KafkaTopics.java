package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;

final class KafkaTopics {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    // O Kafka apaga blocos inteiros, e um bloco só vence com a mensagem mais nova dele. Blocos curtos em relação à
    // retenção evitam que uma mensagem fique no servidor muito depois do prazo.
    private static final int SEGMENTS_PER_RETENTION = 24;
    // Um limite de tamanho herdado do servidor apagaria mensagens antes do fim da retenção.
    private static final String UNLIMITED = "-1";

    private final KafkaConnection connection;

    KafkaTopics(KafkaConnection connection) {
        this.connection = connection;
    }

    static Map<String, String> configs(long retentionMillis) {
        return Map.of(
                TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE,
                TopicConfig.RETENTION_MS_CONFIG, Long.toString(retentionMillis),
                TopicConfig.RETENTION_BYTES_CONFIG, UNLIMITED,
                TopicConfig.SEGMENT_MS_CONFIG, Long.toString(Math.max(1, retentionMillis / SEGMENTS_PER_RETENTION))
        );
    }

    private int partitions(String topicName) {
        return ask(admin -> admin.describeTopics(List.of(topicName)).topicNameValues().get(topicName)).partitions().size();
    }

    private Config config(String topicName) {
        ConfigResource resource = resource(topicName);
        return ask(admin -> admin.describeConfigs(List.of(resource)).values().get(resource));
    }

    int createOrAdjust(String topicName, int partitions, Map<String, String> configs) {
        try {
            return adjust(topicName, configs);
        } catch (UnknownTopicOrPartitionException missing) {
            try {
                NewTopic topic = new NewTopic(topicName, Optional.of(partitions), Optional.empty()).configs(configs);
                ask(admin -> admin.createTopics(List.of(topic)).all());
                return partitions;
            } catch (TopicExistsException createdByAnotherInstance) {
                return adjust(topicName, configs);
            }
        }
    }

    private int adjust(String topicName, Map<String, String> configs) {
        int partitions = partitions(topicName);
        Config current = config(topicName);
        List<AlterConfigOp> changes = configs.entrySet().stream()
                .filter(config -> !config.getValue().equals(current.get(config.getKey()).value()))
                .map(config -> new AlterConfigOp(
                        new ConfigEntry(config.getKey(), config.getValue()), AlterConfigOp.OpType.SET
                ))
                .toList();
        if (!changes.isEmpty()) {
            ask(admin -> admin.incrementalAlterConfigs(Map.of(resource(topicName), changes)).all());
        }
        return partitions;
    }

    private <T> T ask(Function<Admin, KafkaFuture<T>> question) {
        return connection.ask(Deadline.after(TIMEOUT), question);
    }

    private static ConfigResource resource(String topicName) {
        return new ConfigResource(ConfigResource.Type.TOPIC, topicName);
    }
}
