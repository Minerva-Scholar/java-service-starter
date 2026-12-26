package org.minervascholar.starter.messaging.kafka.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection.StoredMessage;
import org.minervascholar.starter.messaging.testing.MessagingTestServer;

class KafkaTestConnectionTest {

    private static final Duration ANSWER_LIMIT = Duration.ofSeconds(10);
    private static final Duration SHORT_LIMIT = Duration.ofSeconds(1);
    private static final Duration LIMIT_WITH_MARGIN = Duration.ofSeconds(5);
    private static final String PROTOCOL_PROPERTY = "spring.kafka.security.protocol";
    private static final String WITHOUT_AUTHENTICATION = "PLAINTEXT";
    private static final String KEY = "7";
    private static final String BEFORE = "before";
    private static final String AFTER = "after";

    private final String topic = "people.connection-" + UUID.randomUUID().toString().substring(0, 8) + ".v1";

    @Test
    void readsOnlyTheMessagesOfTheTest() {
        MessagingTestServer server = ServiceLoader.load(MessagingTestServer.class).findFirst().orElseThrow();
        try (MessagingTestConnection connection = server.connect(ANSWER_LIMIT)) {
            assertThat(connection.isReady(topic)).isFalse();
            assertThat(connection.messagesOfTheTest(topic)).isEmpty();

            connection.createTopic(topic);
            connection.createTopic(topic);
            connection.send(topic, KEY, BEFORE.getBytes(StandardCharsets.UTF_8));
            connection.startTest(Set.of(topic));
            connection.send(topic, KEY, AFTER.getBytes(StandardCharsets.UTF_8));

            assertThat(connection.isReady(topic)).isTrue();
            assertThat(connection.messagesOfTheTest(topic)).containsExactly(new StoredMessage(KEY, AFTER));
        }
    }

    @Test
    void ignoresTheAuthenticationOfTheEnvironment() {
        assertThat(new KafkaMessagingTestServer().connectionProperties())
                .containsEntry(PROTOCOL_PROPERTY, WITHOUT_AUTHENTICATION);
    }

    @Test
    void doesNotWaitLongForAServerThatDoesNotAnswer() throws Exception {
        try (ServerSocket mute = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
             MessagingTestConnection connection =
                     new KafkaTestConnection("127.0.0.1:" + mute.getLocalPort(), SHORT_LIMIT)) {
            long start = System.nanoTime();

            assertThatExceptionOfType(AssertionError.class)
                    .isThrownBy(() -> connection.messagesOfTheTest(topic))
                    .withMessageContaining("did not answer");
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(LIMIT_WITH_MARGIN);
        }
    }
}
