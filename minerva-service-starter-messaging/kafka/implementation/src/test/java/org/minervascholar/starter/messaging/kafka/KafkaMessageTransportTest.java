package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.DescribeTopicsOptions;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.apache.kafka.common.internals.KafkaFutureImpl;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.InvalidMessageException;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.TopicNames;
import org.minervascholar.starter.web.ServiceUnavailableException;

class KafkaMessageTransportTest {

    private static final MessageTopic TOPIC = MessageTopic.commands("notification.email.v1");
    private static final String KEY = "7";
    private static final byte[] BODY = {1};
    private static final Duration PUBLISH_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration MARGIN = Duration.ofMillis(500);

    private final MockProducer<String, byte[]> first = producer(false);
    private final MockProducer<String, byte[]> second = producer(true);
    private final Deque<MockProducer<String, byte[]>> producers = new ArrayDeque<>(List.of(first, second));
    private final Admin admin = mock(Admin.class);
    private final KafkaMessageTransport transport = new KafkaMessageTransport(
            new KafkaConnection(producers::poll, () -> admin, PUBLISH_TIMEOUT),
            new TopicNames("", "people")
    );

    @BeforeEach
    void topicExists() {
        DescribeTopicsResult result = mock(DescribeTopicsResult.class);
        when(result.allTopicNames()).thenReturn(KafkaFuture.completedFuture(Map.of()));
        when(admin.describeTopics(anyCollection(), any(DescribeTopicsOptions.class))).thenReturn(result);
    }

    @Test
    void closesTheProducerThatDidNotConfirmInTime() {
        long startedAt = System.nanoTime();

        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(this::send);

        assertThat(Duration.ofNanos(System.nanoTime() - startedAt)).isLessThan(PUBLISH_TIMEOUT.plus(MARGIN));
        assertThat(first.closed()).isTrue();
        send();
        assertThat(second.history()).hasSize(1);
    }

    @Test
    void replacesAProducerThatFailed() {
        first.sendException = new SaslAuthenticationException("refused");

        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(this::send);

        assertThat(first.closed()).isTrue();
        send();
        assertThat(second.history()).hasSize(1);
    }

    @Test
    void answersUnavailableWhenAnotherFailureClosedTheProducer() {
        first.close();

        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(this::send);
    }

    @Test
    void keepsTheProducerWhenOnlyTheTopicIsRefused() {
        first.sendException = new TopicAuthorizationException("refused");

        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(this::send);

        assertThat(first.closed()).isFalse();
    }

    @Test
    void replacesTheAdminThatDidNotAnswerInTime() {
        DescribeTopicsResult unanswered = mock(DescribeTopicsResult.class);
        when(unanswered.allTopicNames()).thenReturn(new KafkaFutureImpl<>());
        when(admin.describeTopics(anyCollection(), any(DescribeTopicsOptions.class))).thenReturn(unanswered);

        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(this::send);

        verify(admin).close(Duration.ZERO);
        assertThat(first.closed()).isFalse();
    }

    @Test
    void keepsTheProducerWhenTheMessageIsTooLarge() {
        first.sendException = new RecordTooLargeException("too large");

        assertThatExceptionOfType(InvalidMessageException.class).isThrownBy(this::send);

        assertThat(first.closed()).isFalse();
    }

    private void send() {
        transport.send(TOPIC, KEY, BODY);
    }

    private static MockProducer<String, byte[]> producer(boolean autoComplete) {
        return new MockProducer<>(autoComplete, null, new StringSerializer(), new ByteArraySerializer());
    }
}
