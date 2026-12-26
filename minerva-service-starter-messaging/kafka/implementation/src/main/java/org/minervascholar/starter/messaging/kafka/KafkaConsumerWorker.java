package org.minervascholar.starter.messaging.kafka;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.apache.kafka.clients.consumer.CloseOptions;
import org.apache.kafka.clients.consumer.CommitFailedException;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.RebalanceInProgressException;
import org.apache.kafka.common.errors.TimeoutException;
import org.minervascholar.starter.messaging.MessageConsumer;
import org.minervascholar.starter.messaging.MessageProcessing;
import org.minervascholar.starter.messaging.MessageProcessor;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.ProcessingResult;
import org.minervascholar.starter.messaging.ProcessingResult.Completed;
import org.minervascholar.starter.messaging.ProcessingResult.DeadLetter;
import org.minervascholar.starter.messaging.ProcessingResult.RetryAfter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Uma thread fala com o Kafka e outra roda o tratamento. Assim o consumidor continua consultando o servidor durante um
// tratamento lento ou uma espera, e não é tirado do grupo, o que faria a mensagem voltar sem fim.
final class KafkaConsumerWorker implements ConsumerRebalanceListener {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerWorker.class);
    private static final Duration IDLE_POLL = Duration.ofMillis(200);
    private static final Duration KEEP_ALIVE = Duration.ofMillis(100);
    private static final Duration TOPIC_CHECK_INTERVAL = Duration.ofSeconds(1);
    private static final Duration RETRY_INTERVAL = Duration.ofSeconds(5);
    private static final Duration COMMIT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(5);

    private final String name;
    private final MessageTopic topic;
    private final String topicName;
    private final MessageConsumer consumer;
    private final MessageProcessor processor;
    private final KafkaDeadLetters deadLetters;
    private final Supplier<Consumer<byte[], byte[]>> clients;
    private final Duration deadLettersCheckInterval;
    private final Duration rebalanceLimit;
    private final CountDownLatch stopRequested = new CountDownLatch(1);
    private final ExecutorService handlerThread;
    private volatile Deadline stopDeadline;
    private Thread thread;
    private Consumer<byte[], byte[]> client;
    private Delivery current;
    private Deadline nextDeadLettersCheck;
    private Class<?> reported;

    KafkaConsumerWorker(
            String name,
            MessageConsumer consumer,
            String topicName,
            MessageProcessor processor,
            KafkaDeadLetters deadLetters,
            Supplier<Consumer<byte[], byte[]>> clients,
            Duration deadLettersCheckInterval,
            Duration rebalanceLimit
    ) {
        this.name = name;
        this.consumer = consumer;
        this.topic = consumer.topic();
        this.topicName = topicName;
        this.processor = processor;
        this.deadLetters = deadLetters;
        this.clients = clients;
        this.deadLettersCheckInterval = deadLettersCheckInterval;
        this.rebalanceLimit = rebalanceLimit;
        this.handlerThread = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("messaging-handler-" + name).factory()
        );
    }

    void start() {
        thread = Thread.ofPlatform().daemon().name("messaging-consumer-" + name).start(this::run);
    }

    void requestStop(Deadline limit) {
        stopDeadline = limit;
        stopRequested.countDown();
    }

    void awaitStop(Deadline limit) {
        try {
            thread.join(limit.remaining());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
        if (current != null) {
            client.pause(partitions);
        }
    }

    // Outra instância vai receber estas partições. Esperar o tratamento em andamento evita que as duas tratem a mesma
    // mensagem ao mesmo tempo.
    @Override
    public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
        if (current == null || !partitions.contains(current.partition)) {
            return;
        }
        if (current.handled || finishedWithin(Deadline.after(rebalanceLimit))) {
            try {
                client.commitSync(current.confirmation(), COMMIT_TIMEOUT);
            } catch (KafkaException exception) {
                log.warn("A message of topic '{}' was handled, but could not be confirmed. It will be received again",
                        topic, exception);
            }
        }
        current.owned = false;
    }

    @Override
    public void onPartitionsLost(Collection<TopicPartition> partitions) {
        if (current != null && partitions.contains(current.partition)) {
            current.owned = false;
        }
    }

    private void run() {
        try {
            while (!stopping()) {
                consumeUntilAFailure();
            }
        } finally {
            handlerThread.shutdownNow();
        }
    }

    private void consumeUntilAFailure() {
        try {
            if (deadLetters.prepare()) {
                consume();
            } else {
                waitForTheTopic();
            }
        } catch (Throwable failure) {
            report(failure);
            stopsWithin(RETRY_INTERVAL);
        }
    }

    private void waitForTheTopic() {
        if (reported != UnknownTopic.class) {
            reported = UnknownTopic.class;
            log.info("Topic '{}' does not exist yet. The consumption starts when it is created", topic);
        }
        stopsWithin(TOPIC_CHECK_INTERVAL);
    }

    private void consume() {
        client = clients.get();
        try {
            client.subscribe(List.of(topicName), this);
            log.info("Consuming topic '{}'", topic);
            nextDeadLettersCheck = Deadline.after(deadLettersCheckInterval);
            while (!stopping()) {
                client.poll(IDLE_POLL).forEach(this::deliver);
                reported = null;
                adjustDeadLettersWhenDue();
            }
        } finally {
            current = null;
            client.close(CloseOptions.timeout(CLOSE_TIMEOUT));
        }
    }

    private void deliver(ConsumerRecord<byte[], byte[]> message) {
        current = new Delivery(message);
        String key = message.key() == null ? null : new String(message.key(), StandardCharsets.UTF_8);
        MessageProcessing processing = processor.start(consumer, key, message.value());
        if (handled(processing, message)) {
            current.handled = true;
            confirm();
        }
        current = null;
        client.resume(client.assignment());
    }

    private boolean handled(MessageProcessing processing, ConsumerRecord<byte[], byte[]> message) {
        while (true) {
            current.attempt = handlerThread.submit(processing::attempt);
            ProcessingResult result = awaitAttemptWhilePolling();
            if (result == null) {
                return false;
            }
            switch (result) {
                case Completed completed -> {
                    return true;
                }
                case DeadLetter deadLetter -> {
                    return stored(message, deadLetter.reason());
                }
                case RetryAfter retry -> {
                    if (!waitedWhilePolling(retry.delay())) {
                        return false;
                    }
                }
            }
        }
    }

    private boolean stored(ConsumerRecord<byte[], byte[]> message, String reason) {
        while (!storedOnce(message, reason)) {
            if (!waitedWhilePolling(RETRY_INTERVAL)) {
                return false;
            }
            adjustDeadLetters();
        }
        return true;
    }

    // Uma falha que saísse daqui reiniciaria o consumo e repetiria um tratamento já esgotado.
    private boolean storedOnce(ConsumerRecord<byte[], byte[]> message, String reason) {
        try {
            deadLetters.store(message, reason);
            return true;
        } catch (Throwable failure) {
            report(failure);
            return false;
        }
    }

    // O dono do tópico pode mudar a retenção enquanto o consumidor está no ar.
    private void adjustDeadLetters() {
        nextDeadLettersCheck = Deadline.after(deadLettersCheckInterval);
        try {
            deadLetters.prepare();
        } catch (Throwable failure) {
            report(failure);
        }
    }

    private void adjustDeadLettersWhenDue() {
        if (nextDeadLettersCheck.remaining().isZero()) {
            adjustDeadLetters();
        }
    }

    private void confirm() {
        while (current.owned) {
            try {
                client.commitSync(current.confirmation(), COMMIT_TIMEOUT);
                return;
            } catch (CommitFailedException partitionLost) {
                return;
            } catch (RebalanceInProgressException | TimeoutException exception) {
                if (stopLimitReached()) {
                    return;
                }
                keepPolling(KEEP_ALIVE);
            }
        }
    }

    private ProcessingResult awaitAttemptWhilePolling() {
        while (current.owned) {
            ProcessingResult result = attemptWithin(KEEP_ALIVE);
            if (result != null) {
                return result;
            }
            if (stopLimitReached()) {
                current.attempt.cancel(true);
                return null;
            }
            keepPolling(Duration.ZERO);
        }
        return null;
    }

    private boolean finishedWithin(Deadline deadline) {
        ProcessingResult result = attemptWithin(Duration.ZERO);
        while (result == null && !deadline.remaining().isZero() && !stopLimitReached()) {
            result = attemptWithin(KEEP_ALIVE);
        }
        return result instanceof Completed
                || result instanceof DeadLetter deadLetter && storedOnce(current.message, deadLetter.reason());
    }

    private ProcessingResult attemptWithin(Duration limit) {
        try {
            return current.attempt.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException running) {
            return null;
        } catch (ExecutionException exception) {
            // A causa pode citar o conteúdo de um tópico protegido.
            throw new IllegalStateException("The handling failed with " + exception.getCause().getClass().getName());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private boolean waitedWhilePolling(Duration duration) {
        Deadline deadline = Deadline.after(duration);
        while (current.owned && !stopping() && !deadline.remaining().isZero()) {
            Duration remaining = deadline.remaining();
            keepPolling(remaining.compareTo(KEEP_ALIVE) < 0 ? remaining : KEEP_ALIVE);
            adjustDeadLettersWhenDue();
        }
        return current.owned && !stopping();
    }

    private void keepPolling(Duration limit) {
        client.pause(client.assignment());
        if (!client.poll(limit).isEmpty()) {
            throw new IllegalStateException("A paused partition of topic '" + topic + "' returned messages.");
        }
    }

    private void report(Throwable failure) {
        if (reported != failure.getClass()) {
            reported = failure.getClass();
            log.warn("The consumption of topic '{}' was interrupted. Trying again every {} seconds",
                    topic, RETRY_INTERVAL.toSeconds(), failure);
        }
    }

    private boolean stopping() {
        return stopRequested.getCount() == 0;
    }

    private boolean stopLimitReached() {
        return stopping() && stopDeadline.remaining().isZero();
    }

    private void stopsWithin(Duration duration) {
        try {
            stopRequested.await(duration.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class UnknownTopic {
    }

    private static final class Delivery {

        private final ConsumerRecord<byte[], byte[]> message;
        private final TopicPartition partition;
        private Future<ProcessingResult> attempt;
        private boolean handled;
        private boolean owned = true;

        private Delivery(ConsumerRecord<byte[], byte[]> message) {
            this.message = message;
            this.partition = new TopicPartition(message.topic(), message.partition());
        }

        private Map<TopicPartition, OffsetAndMetadata> confirmation() {
            return Map.of(partition, new OffsetAndMetadata(message.offset() + 1));
        }
    }
}
