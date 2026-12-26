package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.kafka.clients.admin.DescribeTopicsOptions;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.minervascholar.starter.messaging.InvalidMessageException;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessageTransport;
import org.minervascholar.starter.messaging.TopicNames;
import org.minervascholar.starter.web.ServiceUnavailableException;

public class KafkaMessageTransport implements MessageTransport {

    private static final Duration TOPIC_CHECK_VALIDITY = Duration.ofMinutes(1);

    private final KafkaConnection connection;
    private final TopicNames topicNames;
    private final Map<String, Long> checkedTopics = new ConcurrentHashMap<>();

    public KafkaMessageTransport(KafkaConnection connection, TopicNames topicNames) {
        this.connection = connection;
        this.topicNames = topicNames;
    }

    @Override
    public void send(MessageTopic topic, String key, byte[] body) {
        String topicName = topicNames.onServer(topic);
        Duration timeout = connection.publishTimeout();
        Deadline deadline = Deadline.after(timeout);
        // O envio pode bloquear por max.block.ms, então a preparação precisa terminar antes disso.
        Deadline preparation = Deadline.after(timeout.minus(KafkaConnection.maxBlock(timeout)));
        try {
            requireTopic(topicName, preparation);
            send(connection.producer(preparation), new ProducerRecord<>(topicName, key, body), deadline);
        } catch (RecordTooLargeException exception) {
            throw new InvalidMessageException("Message exceeds the size accepted by topic '" + topic + "'.", exception);
        } catch (KafkaException exception) {
            checkedTopics.remove(topicName);
            throw new ServiceUnavailableException(exception);
        }
    }

    private void send(Producer<String, byte[]> producer, ProducerRecord<String, byte[]> message, Deadline deadline) {
        try {
            KafkaFutures.await(producer.send(message), deadline);
        } catch (RecordTooLargeException | TopicAuthorizationException refusedOnlyThisMessage) {
            throw refusedOnlyThisMessage;
        } catch (KafkaException exception) {
            connection.discard(producer);
            throw exception;
        } catch (IllegalStateException closedByAnotherFailure) {
            throw new KafkaException(closedByAnotherFailure);
        }
    }

    // O produtor sempre pede a criação de um tópico ausente, e um servidor que a aceite o criaria com a configuração
    // errada. Por isso a existência é conferida antes, sem usar o produtor.
    private void requireTopic(String topicName, Deadline deadline) {
        long now = System.nanoTime();
        Long checkedAt = checkedTopics.get(topicName);
        if (checkedAt != null && now - checkedAt < TOPIC_CHECK_VALIDITY.toNanos()) {
            return;
        }
        connection.ask(deadline, admin -> admin
                .describeTopics(List.of(topicName), new DescribeTopicsOptions().timeoutMs(deadline.remainingMillis()))
                .allTopicNames());
        checkedTopics.put(topicName, now);
    }
}
