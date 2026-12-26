package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.List;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.DescribeConfigsOptions;
import org.apache.kafka.clients.admin.DescribeTopicsOptions;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.NotEnoughReplicasException;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.TopicNames;
import org.minervascholar.starter.web.ServiceUnavailableException;

public class KafkaMessagingAvailability implements MessagingAvailability {

    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final KafkaConnection connection;
    private final TopicNames topicNames;
    private final PayloadProtection payloadProtection;

    public KafkaMessagingAvailability(
            KafkaConnection connection,
            TopicNames topicNames,
            PayloadProtection payloadProtection
    ) {
        this.connection = connection;
        this.topicNames = topicNames;
        this.payloadProtection = payloadProtection;
    }

    @Override
    public void requireAvailable(MessageTopic topic) {
        payloadProtection.requireConsistent(topic);
        try {
            requireWritable(topicNames.onServer(topic));
        } catch (KafkaException exception) {
            throw new ServiceUnavailableException(exception);
        }
    }

    private void requireWritable(String topicName) {
        Deadline deadline = Deadline.after(TIMEOUT);
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topicName);
        TopicDescription description = connection.ask(deadline, admin -> admin
                .describeTopics(List.of(topicName), new DescribeTopicsOptions().timeoutMs(deadline.remainingMillis()))
                .topicNameValues()
                .get(topicName));
        Config config = connection.ask(deadline, admin -> admin
                .describeConfigs(List.of(resource), new DescribeConfigsOptions().timeoutMs(deadline.remainingMillis()))
                .values()
                .get(resource));

        int minInSyncReplicas = Integer.parseInt(config.get(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG).value());
        boolean writable = description.partitions().stream().allMatch(partition ->
                partition.leader() != null
                        && !partition.leader().isEmpty()
                        && partition.isr().size() >= minInSyncReplicas
        );
        if (!writable) {
            throw new NotEnoughReplicasException("Topic '" + topicName + "' has a partition that rejects messages.");
        }
    }
}
