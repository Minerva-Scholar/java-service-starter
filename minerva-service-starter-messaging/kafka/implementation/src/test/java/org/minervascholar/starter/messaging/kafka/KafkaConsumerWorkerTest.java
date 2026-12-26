package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.validation.Validation;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.minervascholar.starter.messaging.EnvelopeSerializer;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessageConsumer;
import org.minervascholar.starter.messaging.MessageProcessor;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.RejectedMessageException;
import org.minervascholar.starter.messaging.RetryLaterException;

@Timeout(60)
class KafkaConsumerWorkerTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String EVENT = "people.affiliation.changed";
    private static final TopicPartition FIRST = new TopicPartition(TOPIC.name(), 0);
    private static final TopicPartition SECOND = new TopicPartition(TOPIC.name(), 1);
    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final Duration CHECK_INTERVAL = Duration.ofMillis(300);
    private static final Duration HANDLING = Duration.ofMillis(500);
    private static final PayloadProtection PROTECTION = new PayloadProtection(Map.of());

    private final Map<TopicPartition, OffsetAndMetadata> confirmed = new ConcurrentHashMap<>();
    private final MockConsumer<byte[], byte[]> client = new MockConsumer<>("earliest") {
        @Override
        public synchronized void commitSync(Map<TopicPartition, OffsetAndMetadata> offsets, Duration timeout) {
            super.commitSync(offsets, timeout);
            confirmed.putAll(offsets);
        }
    };
    private final KafkaDeadLetters deadLetters = mock(KafkaDeadLetters.class);
    private volatile Optional<RuntimeException> failure = Optional.empty();
    private final List<Integer> handled = new CopyOnWriteArrayList<>();
    private final CountDownLatch started = new CountDownLatch(1);
    private final KafkaConsumerWorker worker = new KafkaConsumerWorker(
            TOPIC.name(),
            MessageConsumer.of(TOPIC).on(EVENT, Changed.class, message -> {
                started.countDown();
                Thread.sleep(HANDLING);
                handled.add(message.payload().number());
                failure.ifPresent(exception -> {
                    throw exception;
                });
            }),
            TOPIC.name(),
            new MessageProcessor(PROTECTION, Validation.buildDefaultValidatorFactory().getValidator()),
            deadLetters,
            () -> client,
            CHECK_INTERVAL,
            LIMIT
    );

    @BeforeEach
    void startWithTheFirstPartition() {
        when(deadLetters.prepare()).thenThrow(new OutOfMemoryError("first try")).thenReturn(true);
        client.updateBeginningOffsets(Map.of(FIRST, 0L, SECOND, 0L));
        client.schedulePollTask(() -> {
            client.rebalance(List.of(FIRST));
            client.addRecord(message(FIRST, 1));
        });
        worker.start();
    }

    @AfterEach
    void stop() {
        worker.requestStop(Deadline.after(LIMIT));
        worker.awaitStop(Deadline.after(LIMIT));
    }

    @Test
    void confirmsTheMessageInProgressBeforeGivingItsPartitionAway() throws Exception {
        List<Integer> handledWhenGivenAway = new CopyOnWriteArrayList<>();
        Map<TopicPartition, OffsetAndMetadata> confirmedWhenGivenAway = new ConcurrentHashMap<>();
        CountDownLatch givenAway = new CountDownLatch(1);
        started.await();

        client.schedulePollTask(() -> {
            client.rebalance(List.of());
            handledWhenGivenAway.addAll(handled);
            confirmedWhenGivenAway.putAll(confirmed);
            givenAway.countDown();
        });

        assertThat(givenAway.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(handledWhenGivenAway).containsExactly(1);
        assertThat(confirmedWhenGivenAway).containsOnly(Map.entry(FIRST, new OffsetAndMetadata(1)));
    }

    @Test
    void readsAPartitionReceivedDuringAMessageOnlyAfterIt() throws Exception {
        started.await();

        client.schedulePollTask(() -> {
            client.rebalance(List.of(FIRST, SECOND));
            client.addRecord(message(SECOND, 2));
        });

        await().atMost(LIMIT).untilAsserted(() -> assertThat(confirmed).containsOnly(
                Map.entry(FIRST, new OffsetAndMetadata(1)), Map.entry(SECOND, new OffsetAndMetadata(1))
        ));
        assertThat(handled).containsExactly(1, 2);
    }

    @Test
    void keepsAdjustingTheDeadLetters() {
        await().atMost(LIMIT).untilAsserted(() -> verify(deadLetters, atLeast(4)).prepare());
    }

    @Test
    void storesInTheDeadLettersAMessageRefusedWhileItsPartitionIsGivenAway() throws Exception {
        failure = Optional.of(new RejectedMessageException("refused"));
        CountDownLatch givenAway = new CountDownLatch(1);
        started.await();

        client.schedulePollTask(() -> {
            client.rebalance(List.of());
            givenAway.countDown();
        });

        assertThat(givenAway.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        verify(deadLetters).store(any(), contains("refused"));
        assertThat(confirmed).containsOnly(Map.entry(FIRST, new OffsetAndMetadata(1)));
    }

    @Test
    void triesOnlyTheStorageAgainWhenTheDeadLettersFail() {
        failure = Optional.of(new RejectedMessageException("refused"));
        doThrow(new OutOfMemoryError("first try")).doNothing().when(deadLetters).store(any(), any());

        await().atMost(LIMIT.multipliedBy(2)).untilAsserted(() ->
                assertThat(confirmed).containsOnly(Map.entry(FIRST, new OffsetAndMetadata(1))));

        verify(deadLetters, times(2)).store(any(), any());
        assertThat(handled).containsExactly(1);
    }

    @Test
    void keepsAdjustingTheDeadLettersDuringALongWait() {
        failure = Optional.of(new RetryLaterException("provider is down", Duration.ofHours(1)));

        await().atMost(LIMIT).untilAsserted(() -> verify(deadLetters, atLeast(4)).prepare());
        assertThat(handled).containsExactly(1);
    }

    private static ConsumerRecord<byte[], byte[]> message(TopicPartition partition, int number) {
        byte[] body = new EnvelopeSerializer("people", PROTECTION)
                .serialize(TOPIC, Message.of(EVENT, "7", Map.of("number", number)));
        return new ConsumerRecord<>(partition.topic(), partition.partition(), 0, "7".getBytes(StandardCharsets.UTF_8), body);
    }

    record Changed(Integer number) {
    }
}
