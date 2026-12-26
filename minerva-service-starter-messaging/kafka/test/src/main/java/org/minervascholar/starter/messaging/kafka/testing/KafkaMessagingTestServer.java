package org.minervascholar.starter.messaging.kafka.testing;

import java.time.Duration;
import java.util.Map;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection;
import org.minervascholar.starter.messaging.testing.MessagingTestServer;
import org.testcontainers.kafka.KafkaContainer;

public class KafkaMessagingTestServer implements MessagingTestServer {

    public static final String IMAGE = "apache/kafka:4.3.2";

    private static final KafkaContainer KAFKA = new KafkaContainer(IMAGE)
            .withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false");

    @Override
    public Map<String, String> connectionProperties() {
        return Map.of(
                "spring.kafka.bootstrap-servers", address(),
                "spring.kafka.security.protocol", "PLAINTEXT"
        );
    }

    @Override
    public MessagingTestConnection connect(Duration answerLimit) {
        return new KafkaTestConnection(address(), answerLimit);
    }

    private static synchronized String address() {
        if (!KAFKA.isRunning()) {
            KAFKA.start();
        }
        return KAFKA.getBootstrapServers();
    }
}
