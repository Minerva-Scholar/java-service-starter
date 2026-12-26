package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;

class KafkaClientTest {

    private static final Duration SHORT = Duration.ofMillis(200);
    private static final Duration LONG = Duration.ofSeconds(5);
    private static final String CLIENT = "client";

    private final CountDownLatch addressFound = new CountDownLatch(1);
    private final List<String> closed = new CopyOnWriteArrayList<>();

    @Test
    void waitsForASlowCreationOnlyUntilTheDeadline() {
        KafkaClient<String> client = new KafkaClient<>("test", this::createAfterTheAddressIsFound, this::recordClosing);

        assertThatExceptionOfType(TimeoutException.class).isThrownBy(() -> client.get(Deadline.after(SHORT)));
        addressFound.countDown();

        assertThat(client.get(Deadline.after(LONG))).isEqualTo(CLIENT);
    }

    @Test
    void closesAClientThatIsCreatedAfterTheShutdown() {
        KafkaClient<String> client = new KafkaClient<>("test", this::createAfterTheAddressIsFound, this::recordClosing);
        assertThatExceptionOfType(TimeoutException.class).isThrownBy(() -> client.get(Deadline.after(SHORT)));

        client.close();
        assertThat(closed).isEmpty();
        addressFound.countDown();

        await().atMost(LONG).untilAsserted(() -> assertThat(closed).containsExactly(CLIENT));
        assertThatExceptionOfType(KafkaException.class).isThrownBy(() -> client.get(Deadline.after(LONG)));
    }

    @Test
    void triesAgainAfterAFailedCreation() {
        AtomicInteger attempts = new AtomicInteger();
        KafkaClient<String> client = new KafkaClient<>("test", () -> {
            if (attempts.incrementAndGet() == 1) {
                throw new KafkaException("unknown address");
            }
            return CLIENT;
        }, this::recordClosing);

        assertThatExceptionOfType(KafkaException.class).isThrownBy(() -> client.get(Deadline.after(LONG)));
        assertThat(client.get(Deadline.after(LONG))).isEqualTo(CLIENT);
    }

    @Test
    void ignoresAStaleClientWhenTheReplacementCouldNotBeCreated() {
        AtomicInteger attempts = new AtomicInteger();
        KafkaClient<String> client = new KafkaClient<>("test", () -> {
            if (attempts.incrementAndGet() == 2) {
                throw new KafkaException("unknown address");
            }
            return CLIENT;
        }, this::recordClosing);
        String stale = client.get(Deadline.after(LONG));
        client.discard(stale);
        assertThatExceptionOfType(KafkaException.class).isThrownBy(() -> client.get(Deadline.after(LONG)));

        client.discard(stale);

        assertThat(closed).containsExactly(CLIENT);
    }

    @Test
    void doesNotWaitForASlowClosing() {
        CountDownLatch networkFinished = new CountDownLatch(1);
        KafkaClient<String> client = new KafkaClient<>("test", () -> CLIENT, (discarded, timeout) -> {
            awaitQuietly(networkFinished);
            recordClosing(discarded, timeout);
        });
        String discarded = client.get(Deadline.after(LONG));
        long startedAt = System.nanoTime();

        client.discard(discarded);

        assertThat(Duration.ofNanos(System.nanoTime() - startedAt)).isLessThan(Duration.ofSeconds(1));
        assertThat(closed).isEmpty();
        networkFinished.countDown();
        await().atMost(LONG).untilAsserted(() -> assertThat(closed).containsExactly(CLIENT));
    }

    private void recordClosing(String client, Duration timeout) {
        closed.add(client);
    }

    private String createAfterTheAddressIsFound() {
        awaitQuietly(addressFound);
        return CLIENT;
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
