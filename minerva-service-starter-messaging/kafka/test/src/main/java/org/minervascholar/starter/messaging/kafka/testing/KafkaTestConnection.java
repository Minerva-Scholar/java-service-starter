package org.minervascholar.starter.messaging.kafka.testing;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection;

class KafkaTestConnection implements MessagingTestConnection {

    private static final Duration POLL = Duration.ofMillis(100);
    private static final short ONE_REPLICA = 1;

    private final Duration answerLimit;
    private final Admin admin;
    private final KafkaProducer<String, byte[]> producer;
    private final KafkaConsumer<String, String> consumer;
    private Map<TopicPartition, Long> testStart = Map.of();

    KafkaTestConnection(String address, Duration answerLimit) {
        this.answerLimit = answerLimit;
        int limit = Math.toIntExact(answerLimit.toMillis());
        this.admin = Admin.create(Map.of(
                "bootstrap.servers", address,
                "request.timeout.ms", limit,
                "default.api.timeout.ms", limit
        ));
        this.producer = new KafkaProducer<>(
                Map.of(
                        "bootstrap.servers", address,
                        "linger.ms", 0,
                        "max.block.ms", limit,
                        "request.timeout.ms", limit,
                        "delivery.timeout.ms", limit
                ),
                new StringSerializer(),
                new ByteArraySerializer()
        );
        this.consumer = new KafkaConsumer<>(
                Map.of(
                        "bootstrap.servers", address,
                        "enable.auto.commit", false,
                        "allow.auto.create.topics", false,
                        "request.timeout.ms", limit,
                        "default.api.timeout.ms", limit
                ),
                new StringDeserializer(),
                new StringDeserializer()
        );
    }

    @Override
    public boolean isReady(String topic) {
        try {
            return result(admin.describeTopics(List.of(topic)).allTopicNames()).get(topic).partitions().stream()
                    .allMatch(partition -> partition.leader() != null);
        } catch (UnknownTopicOrPartitionException missing) {
            return false;
        }
    }

    @Override
    public void createTopic(String topic) {
        try {
            result(admin.createTopics(List.of(
                    new NewTopic(topic, TopicDeclaration.DEFAULT_PARALLELISM, ONE_REPLICA)
            )).all());
        } catch (TopicExistsException createdMeanwhile) {
            // Outra criação do mesmo tópico terminou antes, e ele já existe.
        }
    }

    @Override
    public void send(String topic, String key, byte[] body) {
        result(producer.send(new ProducerRecord<>(topic, key, body)));
    }

    @Override
    public void startTest(Set<String> topics) {
        List<TopicPartition> partitions = partitions(topics);
        try {
            testStart = consumer.endOffsets(partitions);
        } catch (TimeoutException timeout) {
            throw noAnswer(timeout);
        }
    }

    @Override
    public List<StoredMessage> messagesOfTheTest(String topic) {
        if (!topics().contains(topic)) {
            return List.of();
        }
        try {
            return read(topic, partitions(Set.of(topic)));
        } catch (TimeoutException timeout) {
            throw noAnswer(timeout);
        }
    }

    @Override
    public void close() {
        producer.close(Duration.ZERO);
        consumer.close();
        admin.close(Duration.ZERO);
    }

    private List<StoredMessage> read(String topic, List<TopicPartition> partitions) {
        long start = System.nanoTime();
        Map<TopicPartition, Long> ends = consumer.endOffsets(partitions);
        consumer.assign(partitions);
        partitions.forEach(partition -> consumer.seek(partition, testStart.getOrDefault(partition, 0L)));
        List<StoredMessage> messages = new ArrayList<>();
        while (partitions.stream().anyMatch(partition -> consumer.position(partition) < ends.get(partition))) {
            if (System.nanoTime() - start > answerLimit.toNanos()) {
                throw new TimeoutException("Topic '" + topic + "' could not be read to the end.");
            }
            consumer.poll(POLL).forEach(message -> messages.add(new StoredMessage(message.key(), message.value())));
        }
        return messages;
    }

    private Set<String> topics() {
        return result(admin.listTopics().names());
    }

    private List<TopicPartition> partitions(Set<String> topics) {
        Map<String, TopicDescription> descriptions = result(admin.describeTopics(topics).allTopicNames());
        return descriptions.values().stream()
                .flatMap(topic -> topic.partitions().stream()
                        .map(partition -> new TopicPartition(topic.name(), partition.partition())))
                .toList();
    }

    private static <T> T result(Future<T> future) {
        try {
            return future.get();
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof TimeoutException timeout) {
                throw noAnswer(timeout);
            }
            throw exception.getCause() instanceof RuntimeException cause
                    ? cause
                    : new IllegalStateException(exception.getCause());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private static AssertionError noAnswer(TimeoutException timeout) {
        return new AssertionError("The messaging server of the tests did not answer in time.", timeout);
    }
}
