package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KafkaDeadLettersTest {

    private static final String TOPIC = "people.affiliation.v1";
    private static final String REASON = "refused";
    private static final ConsumerRecord<byte[], byte[]> MESSAGE =
            new ConsumerRecord<>(TOPIC, 2, 0, new byte[]{7}, new byte[]{1});

    private final MockProducer<byte[], byte[]> first = producer();
    private final MockProducer<byte[], byte[]> second = producer();
    private final Deque<MockProducer<byte[], byte[]>> producers = new ArrayDeque<>(List.of(first, second));
    private final KafkaDeadLetters deadLetters = new KafkaDeadLetters(
            mock(KafkaConnection.class), producers::poll, TOPIC, TOPIC + ".auth.dlt", Duration.ofDays(1)
    );

    @ParameterizedTest
    @ValueSource(classes = {RecordTooLargeException.class, TopicAuthorizationException.class})
    void keepsTheProducerOfTheOtherReadersWhenOnlyAMessageIsRefused(Class<? extends RuntimeException> refusal)
            throws Exception {
        first.sendException = refusal.getConstructor(String.class).newInstance(REASON);

        assertThatExceptionOfType(refusal).isThrownBy(() -> deadLetters.store(MESSAGE, REASON));

        assertThat(first.closed()).isFalse();
    }

    @Test
    void replacesAProducerThatFailed() {
        first.sendException = new SaslAuthenticationException(REASON);

        assertThatExceptionOfType(KafkaException.class).isThrownBy(() -> deadLetters.store(MESSAGE, REASON));
        deadLetters.store(MESSAGE, REASON);

        assertThat(first.closed()).isTrue();
        assertThat(second.history()).hasSize(1);
    }

    @Test
    void reportsAsAFailureOfTheServerAProducerClosedByAnotherReader() {
        first.close();

        assertThatExceptionOfType(KafkaException.class).isThrownBy(() -> deadLetters.store(MESSAGE, REASON));
    }

    private static MockProducer<byte[], byte[]> producer() {
        return new MockProducer<>(true, null, new ByteArraySerializer(), new ByteArraySerializer());
    }
}
