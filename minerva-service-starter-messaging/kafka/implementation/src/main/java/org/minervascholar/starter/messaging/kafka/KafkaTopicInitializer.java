package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.errors.InterruptException;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.messaging.TopicNames;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

// Roda fora da subida e insiste até conseguir, para que o serviço suba mesmo com a mensageria fora do ar.
public class KafkaTopicInitializer implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(KafkaTopicInitializer.class);
    private static final Duration RETRY_INTERVAL = Duration.ofSeconds(5);

    private final KafkaTopics topics;
    private final TopicNames topicNames;
    private final List<TopicDeclaration> declarations;
    private volatile Thread worker;

    public KafkaTopicInitializer(
            KafkaConnection connection,
            TopicNames topicNames,
            List<TopicDeclaration> declarations
    ) {
        this.topics = new KafkaTopics(connection);
        this.topicNames = topicNames;
        this.declarations = declarations;
    }

    @Override
    public void start() {
        if (!declarations.isEmpty()) {
            worker = Thread.ofPlatform().daemon().name("messaging-topics").start(this::initialize);
        }
    }

    @Override
    public void stop() {
        Thread running = worker;
        worker = null;
        if (running != null) {
            running.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return worker != null;
    }

    private void initialize() {
        List<TopicDeclaration> pending = new ArrayList<>(declarations);
        Map<String, Class<?>> reported = new HashMap<>();
        while (!Thread.currentThread().isInterrupted()) {
            pending.removeIf(declaration -> initialized(declaration, reported));
            if (pending.isEmpty() || !waited()) {
                return;
            }
        }
    }

    private boolean initialized(TopicDeclaration declaration, Map<String, Class<?>> reported) {
        String topic = declaration.topic().name();
        try {
            createOrAdjust(declaration);
            log.info("Topic '{}' is ready", topic);
            return true;
        } catch (InterruptException stopping) {
            return false;
        } catch (KafkaException exception) {
            if (reported.put(topic, exception.getClass()) != exception.getClass()) {
                log.warn("Topic '{}' could not be prepared yet. Retrying every {} seconds",
                        topic, RETRY_INTERVAL.toSeconds(), exception);
            }
            return false;
        }
    }

    private static boolean waited() {
        try {
            Thread.sleep(RETRY_INTERVAL);
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void createOrAdjust(TopicDeclaration declaration) {
        int partitions = topics.createOrAdjust(
                topicNames.onServer(declaration.topic()),
                declaration.parallelism(),
                KafkaTopics.configs(declaration.retention().toMillis())
        );
        // Mudar as partições levaria chaves existentes para outra partição e quebraria a ordem.
        if (partitions != declaration.parallelism()) {
            log.warn("Topic '{}' has {} partitions and declares a parallelism of {}. The existing partitions were kept",
                    declaration.topic(), partitions, declaration.parallelism());
        }
    }
}
