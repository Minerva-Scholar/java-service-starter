package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.minervascholar.starter.messaging.JdbcOutbox.PendingMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class OutboxPublication implements RepeatingTask.Work {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublication.class);
    private static final int BATCH = 100;
    private static final Duration BATCH_LIMIT = Duration.ofSeconds(10);

    private final JdbcOutbox outbox;
    private final MessageTransport transport;
    private final Duration pollInterval;
    private final Backoff<String> topics = new Backoff<>();
    private final Backoff<TopicKey> refusedKeys = new Backoff<>();

    OutboxPublication(JdbcOutbox outbox, MessageTransport transport, Duration pollInterval) {
        this.outbox = outbox;
        this.transport = transport;
        this.pollInterval = pollInterval;
    }

    // Descarta também as esperas: sem as mensagens que falharam, a próxima não tem por que esperar.
    public void clear() {
        outbox.clear();
        topics.clear();
        refusedKeys.clear();
    }

    // Uma transação por tópico: a trava é devolvida entre eles, e uma queda repete só as mensagens do último.
    @Override
    public Duration run(BooleanSupplier stopping) {
        boolean more = false;
        for (String topic : outbox.pendingTopics()) {
            if (!stopping.getAsBoolean() && !topics.waiting().contains(topic)) {
                more |= outbox.publishing(() -> publish(topic, stopping), false);
            }
        }
        return more ? Duration.ZERO : pollInterval;
    }

    private boolean publish(String topic, BooleanSupplier stopping) {
        Set<String> skippedKeys = refusedKeys.waiting().stream()
                .filter(refused -> refused.topic().equals(topic))
                .map(TopicKey::key)
                .collect(Collectors.toCollection(HashSet::new));
        List<PendingMessage> pending = outbox.pending(topic, skippedKeys, BATCH);
        long startedAt = System.nanoTime();
        for (PendingMessage message : pending) {
            if (stopping.getAsBoolean()) {
                return false;
            }
            if (System.nanoTime() - startedAt > BATCH_LIMIT.toNanos()) {
                return true;
            }
            if (skippedKeys.contains(message.key())) {
                continue;
            }
            try {
                send(topic, message);
            } catch (InvalidMessageException refused) {
                skippedKeys.add(message.key());
                reportRefusal(topic, message, refused);
            } catch (RuntimeException failure) {
                reportFailure(topic, failure);
                return false;
            }
        }
        return pending.size() == BATCH;
    }

    private void send(String topic, PendingMessage message) {
        byte[] body = outbox.body(message);
        // A mensagem já foi validada ao ser gravada, e o transporte usa só o nome do tópico.
        transport.send(MessageTopic.events(topic), message.key(), body);
        outbox.markAsSent(message);
        refusedKeys.recovered(new TopicKey(topic, message.key()));
        if (topics.recovered(topic)) {
            log.info("The messages of topic '{}' are being published again", topic);
        }
    }

    private void reportFailure(String topic, RuntimeException failure) {
        if (topics.failed(topic)) {
            log.warn("The messages of topic '{}' could not be published. They wait in the outbox", topic, failure);
        }
    }

    private void reportRefusal(String topic, PendingMessage message, InvalidMessageException refused) {
        if (refusedKeys.failed(new TopicKey(topic, message.key()))) {
            log.error("Message '{}' was refused by topic '{}'. It waits in the outbox with the next ones of the same key",
                    message.eventId(), topic, refused);
        }
    }

    private record TopicKey(String topic, String key) {
    }
}
