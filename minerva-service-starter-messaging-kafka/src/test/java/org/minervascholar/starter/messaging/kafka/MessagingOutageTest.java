package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.web.ServiceUnavailableException;
import org.testcontainers.kafka.KafkaContainer;

class MessagingOutageTest {

    private static final Duration RECOVERY_LIMIT = Duration.ofSeconds(60);
    // publish-timeout padrão, com folga para a máquina de teste.
    private static final Duration FAILURE_LIMIT = Duration.ofSeconds(7);
    private static final Duration STARTUP_LIMIT = Duration.ofSeconds(10);
    private static final String VERB = "changed";
    private static final int KAFKA_PORT = 9092;

    private static KafkaContainer kafka;

    @BeforeAll
    static void startServer() throws IOException {
        // Porta fixa no host: o endereço precisa ser o mesmo depois que o container para e volta.
        int port = freePort();
        kafka = new KafkaContainer(KafkaTestServer.IMAGE);
        kafka.setPortBindings(List.of(port + ":" + KAFKA_PORT));
        kafka.start();
    }

    @AfterAll
    static void stopServer() {
        kafka.stop();
    }

    @Test
    void startsWithoutTheServerAndPreparesTheTopicWhenItReturns() {
        MessageTopic topic = MessageTopic.events(KafkaTestServer.uniqueName("affiliation"));
        stopContainer();
        long startedAt = System.nanoTime();

        KafkaTestServer.contextRunner(kafka.getBootstrapServers())
                .withBean(TopicDeclaration.class, () -> TopicDeclaration.of(topic))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(elapsedSince(startedAt)).isLessThan(STARTUP_LIMIT);
                    MessagePublisher publisher = context.getBean(MessagePublisher.class);
                    assertUnavailable(() -> publisher.publish(topic, message(topic, "lost")));
                    assertUnavailable(() -> context.getBean(MessagingAvailability.class).requireAvailable(topic));

                    startContainer();

                    await().atMost(RECOVERY_LIMIT).ignoreExceptions().untilAsserted(() ->
                            context.getBean(MessagingAvailability.class).requireAvailable(topic));
                    publisher.publish(topic, message(topic, "kept"));
                    assertOnlyPublished(topic, "kept");
                });
    }

    @Test
    void neverSendsAMessageThatWasAnsweredWithAnError() {
        MessageTopic topic = MessageTopic.events(KafkaTestServer.uniqueName("affiliation"));

        KafkaTestServer.contextRunner(kafka.getBootstrapServers())
                .withBean(TopicDeclaration.class, () -> TopicDeclaration.of(topic))
                .run(context -> {
                    MessagePublisher publisher = context.getBean(MessagePublisher.class);
                    await().atMost(RECOVERY_LIMIT).ignoreExceptions().untilAsserted(() ->
                            context.getBean(MessagingAvailability.class).requireAvailable(topic));
                    publisher.publish(topic, message(topic, "before"));

                    stopContainer();
                    assertUnavailable(() -> publisher.publish(topic, message(topic, "lost")));
                    startContainer();

                    await().atMost(RECOVERY_LIMIT).ignoreExceptions().untilAsserted(() ->
                            context.getBean(MessagingAvailability.class).requireAvailable(topic));
                    publisher.publish(topic, message(topic, "after"));
                    assertOnlyPublished(topic, "before", "after");
                });
    }

    private static void assertUnavailable(ThrowingCallable call) {
        long startedAt = System.nanoTime();
        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(call);
        assertThat(elapsedSince(startedAt)).isLessThan(FAILURE_LIMIT);
    }

    private static void assertOnlyPublished(MessageTopic topic, String... texts) {
        List<String> bodies = KafkaTestServer.readAll(kafka.getBootstrapServers(), topic.name()).stream()
                .map(record -> record.value())
                .toList();
        assertThat(bodies).hasSize(texts.length);
        assertThat(texts).allSatisfy(text -> assertThat(bodies).anyMatch(body -> body.contains(text)));
    }

    private static Message message(MessageTopic topic, String text) {
        return Message.of(KafkaTestServer.eventType(topic, VERB), "7", Map.of("text", text));
    }

    private static Duration elapsedSince(long startedAt) {
        return Duration.ofNanos(System.nanoTime() - startedAt);
    }

    private static void stopContainer() {
        kafka.getDockerClient().stopContainerCmd(kafka.getContainerId()).exec();
    }

    private static void startContainer() {
        kafka.getDockerClient().startContainerCmd(kafka.getContainerId()).exec();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
