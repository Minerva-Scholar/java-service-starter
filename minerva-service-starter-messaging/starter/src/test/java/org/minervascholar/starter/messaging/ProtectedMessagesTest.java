package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.minervascholar.starter.messaging.testing.AbstractMessagingIntegrationTest;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection;
import org.minervascholar.starter.messaging.testing.MessagingTestServer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "spring.application.name=notification",
        "logging.level.org.minervascholar=TRACE",
        "minerva.messaging.secret-keys.[notification.email.v1].current=" + ProtectedMessagesTest.KEY_ID,
        "minerva.messaging.secret-keys.[notification.email.v1].keys="
                + ProtectedMessagesTest.KEY_ID + "=" + ProtectedMessagesTest.SECRET_KEY
})
class ProtectedMessagesTest extends AbstractMessagingIntegrationTest {

    static final String KEY_ID = "2026-12";
    static final String SECRET_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";

    private static final MessageTopic TOPIC = MessageTopic.commands("notification.email.v1").protectedContent();
    private static final MessageTopic TOPIC_WITHOUT_KEY = MessageTopic.commands("notification.sms.v1").protectedContent();
    private static final String COMMAND = "notification.email.send";
    private static final String KEY = "7";
    private static final String FIELD = "password";
    private static final String CONTENT = "temporary-password";
    private static final String CONTRACT_JSON = """
            {"eventId": "3f0c8f0e-5a55-4c0c-9a53-0c9b5a1f7d21", "eventType": "%s", "payload": {"%s": "%s"}}
            """.formatted(COMMAND, FIELD, CONTENT);
    private static final Duration ANSWER_LIMIT = Duration.ofSeconds(10);

    @Autowired
    private MessagePublisher publisher;

    @Autowired
    private MessagingAvailability availability;

    @Autowired
    private TopicNames topicNames;

    @Test
    void keepsTheContentOutOfTheServerAndOfTheLog(CapturedOutput output) {
        publisher.publish(TOPIC, Message.of(COMMAND, KEY, Map.of(FIELD, CONTENT)));

        assertThat(messaging.messages(TOPIC)).singleElement().satisfies(message ->
                assertThat(message.payload().get(FIELD).asString()).isEqualTo(CONTENT));
        assertThat(storedBodies()).isNotEmpty().allSatisfy(body ->
                assertThat(body).contains(COMMAND, KEY_ID).doesNotContain(FIELD, CONTENT));
        assertThat(output).doesNotContain(CONTENT).doesNotContain(SECRET_KEY);
    }

    @Test
    void encryptsTheExampleOfTheContract() {
        messaging.publishJson(TOPIC, KEY, CONTRACT_JSON);

        assertThat(messaging.messages(TOPIC)).singleElement().satisfies(message ->
                assertThat(message.payload().get(FIELD).asString()).isEqualTo(CONTENT));
        assertThat(storedBodies()).isNotEmpty().allSatisfy(body -> assertThat(body).doesNotContain(CONTENT));
    }

    @Test
    void refusesATopicWithoutAKeyBeforeAnyMessage() {
        assertThatIllegalStateException()
                .isThrownBy(() -> availability.requireAvailable(TOPIC_WITHOUT_KEY))
                .withMessageContaining(TOPIC_WITHOUT_KEY.name());
    }

    @Test
    void refusesATopicWithAKeyThatTheCodeDoesNotProtect() {
        assertThatIllegalStateException()
                .isThrownBy(() -> availability.requireAvailable(MessageTopic.commands(TOPIC.name())))
                .withMessageContaining("protectedContent()");
    }

    private List<String> storedBodies() {
        MessagingTestServer server = ServiceLoader.load(MessagingTestServer.class).findFirst().orElseThrow();
        try (MessagingTestConnection connection = server.connect(ANSWER_LIMIT)) {
            return connection.messagesOfTheTest(topicNames.onServer(TOPIC)).stream()
                    .map(MessagingTestConnection.StoredMessage::body)
                    .toList();
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        TopicDeclaration topic() {
            return TopicDeclaration.of(TOPIC).withRetention(Duration.ofHours(24));
        }
    }
}
