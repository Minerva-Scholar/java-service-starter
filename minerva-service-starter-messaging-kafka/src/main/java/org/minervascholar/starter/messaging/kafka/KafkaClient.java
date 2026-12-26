package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import org.apache.kafka.common.KafkaException;

// O construtor dos clients do Kafka procura o endereço do servidor na rede, sem limite de tempo, e falha quando não o
// encontra. Por isso cada client é criado no primeiro uso e em outra thread, e quem precisa dele espera só até o prazo.
final class KafkaClient<C> {

    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration DISCARD_WAIT = Duration.ofMillis(100);

    private final String name;
    private final Supplier<C> factory;
    private final BiConsumer<C, Duration> closer;
    private CompletableFuture<C> current;
    private boolean closed;

    KafkaClient(String name, Supplier<C> factory, BiConsumer<C, Duration> closer) {
        this.name = name;
        this.factory = factory;
        this.closer = closer;
    }

    C get(Deadline deadline) {
        return KafkaFutures.await(currentOrNew(), deadline);
    }

    // O fechamento imediato proíbe novos envios logo no início, mas depois espera sem limite a rede do client terminar.
    // Por isso ele ocorre em outra thread, e quem descarta não fica preso a ele.
    void discard(C client) {
        synchronized (this) {
            if (!isCurrent(client)) {
                return;
            }
            current = null;
        }
        Thread closing = startThread(() -> closer.accept(client, Duration.ZERO));
        try {
            closing.join(DISCARD_WAIT);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    void close() {
        CompletableFuture<C> last;
        synchronized (this) {
            closed = true;
            last = current;
            current = null;
        }
        if (last != null) {
            last.thenAccept(client -> closer.accept(client, CLOSE_TIMEOUT));
        }
    }

    private synchronized CompletableFuture<C> currentOrNew() {
        if (closed) {
            throw new KafkaException("The " + name + " was closed.");
        }
        if (current == null || current.isCompletedExceptionally()) {
            current = CompletableFuture.supplyAsync(factory, this::startThread);
        }
        return current;
    }

    private boolean isCurrent(C client) {
        return current != null && !current.isCompletedExceptionally() && current.getNow(null) == client;
    }

    private Thread startThread(Runnable task) {
        return Thread.ofPlatform().daemon().name("messaging-" + name).start(task);
    }
}
