package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.IntConsumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.minervascholar.starter.messaging.testing.AbstractMessagingIntegrationTest;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection.StoredMessage;
import org.minervascholar.starter.messaging.testing.PublishedMessage;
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
        "minerva.messaging.secret-keys.[notification.email.v1].current=2026-12",
        "minerva.messaging.secret-keys.[notification.email.v1].keys="
                + "2026-12=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
})
class ConsumptionGuaranteesTest extends AbstractMessagingIntegrationTest {

    private static final MessageTopic EVENTS = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic COMMANDS = MessageTopic.commands("notification.email.v1").protectedContent();
    private static final MessageTopic RESULTS = MessageTopic.events("notification.result.v1");
    private static final String EVENT = "people.affiliation.changed";
    private static final String UNKNOWN_EVENT = "people.affiliation.archived";
    private static final String COMMAND = "notification.email.send";
    private static final String UNKNOWN_COMMAND = "notification.email.cancel";
    private static final String RESULT = "notification.result.created";
    private static final String KEY = "7";
    private static final String CONTENT = "temporary-password";
    private static final Duration LIMIT = Duration.ofSeconds(15);
    private static final Duration RETRY_DELAY = Duration.ofMillis(50);
    private static final String UPPERCASE_ID = "3F0C8F0E-5A55-4C0C-9A53-0C9B5A1F7D21";
    private static final String CONTRACT_JSON = """
            {"eventId": "%s", "eventType": "%s", "occurredAt": "2026-12-22T19:36:58Z", "producer": "auth",
             "correlationId": "request-1", "payload": {"text": "%s"}}
            """.formatted(UPPERCASE_ID, COMMAND, CONTENT);

    @Autowired
    private Handler handler;

    @BeforeEach
    void resetHandler() {
        handler.numbers.clear();
        handler.texts.clear();
        handler.behavior = number -> { };
    }

    @Test
    void keepsTheOrderOfAKeyWhenAMessageFails() {
        handler.behavior = number -> {
            if (number == 2 && handler.numbers.stream().filter(handled -> handled == 2).count() < 3) {
                throw new IllegalStateException("temporary");
            }
        };

        IntStream.rangeClosed(1, 4).forEach(this::publish);

        awaitNumbers(1, 2, 2, 2, 3, 4);
        assertThat(messaging.deadLetters(EVENTS)).isEmpty();
    }

    @Test
    void goesOnAfterMovingAMessageToTheDeadLetters() {
        handler.behavior = number -> {
            if (number == 1) {
                throw handler.numbers.size() % 2 == 0
                        ? new IllegalStateException("one error")
                        : new IllegalArgumentException("another error");
            }
        };

        publish(1);
        publish(2);

        awaitNumbers(1, 1, 1, 2);
        assertThat(messaging.awaitDeadLetters(EVENTS, 1)).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo(KEY);
            assertThat(message.body()).isEqualTo(new String(bodyOf(messaging.messages(EVENTS).getFirst())));
        });
    }

    @Test
    void refusesInvalidMessagesWithoutChangingThem() {
        String incomplete = CONTRACT_JSON.replace(COMMAND, EVENT);

        messaging.publishJson(EVENTS, KEY, "not json");
        messaging.publishJson(EVENTS, KEY, incomplete);
        publish(3);

        assertThat(messaging.awaitDeadLetters(EVENTS, 2)).containsExactly(
                new StoredMessage(KEY, "not json"), new StoredMessage(KEY, incomplete)
        );
        awaitNumbers(3);
    }

    @Test
    void ignoresAnUnknownEvent() {
        messaging.publish(EVENTS, Message.of(UNKNOWN_EVENT, KEY, Map.of()));
        publish(1);

        awaitNumbers(1);
        assertThat(messaging.deadLetters(EVENTS)).isEmpty();
    }

    @Test
    void refusesAnUnknownCommand() {
        messaging.publish(COMMANDS, Message.of(UNKNOWN_COMMAND, KEY, Map.of("text", CONTENT)));

        assertThat(messaging.awaitDeadLetters(COMMANDS, 1)).hasSize(1);
        assertThat(handler.texts).isEmpty();
    }

    @Test
    void postponesWithoutLimitOfAttempts() {
        handler.behavior = number -> {
            if (handler.numbers.size() < 8) {
                throw new RetryLaterException("provider is down", RETRY_DELAY);
            }
        };

        publish(1);

        awaitNumbers(1, 1, 1, 1, 1, 1, 1, 1);
        publish(2);
        awaitNumbers(1, 1, 1, 1, 1, 1, 1, 1, 2);
        assertThat(messaging.deadLetters(EVENTS)).isEmpty();
    }

    @Test
    void rejectsWithoutTryingAgain() {
        handler.behavior = number -> {
            throw new RejectedMessageException("address refused");
        };

        publish(1);

        assertThat(messaging.awaitDeadLetters(EVENTS, 1)).hasSize(1);
        assertThat(handler.numbers).containsExactly(1);
    }

    @Test
    void repeatsTheCorrelationIdInTheMessagesItCauses() {
        publish(1);

        assertThat(messaging.awaitMessages(RESULTS, 1)).singleElement().satisfies(result ->
                assertThat(result.correlationId()).isEqualTo(messaging.messages(EVENTS).getFirst().correlationId()));
    }

    @Test
    void readsAProtectedCommandWithTheIdAsItWasWritten() {
        messaging.publishJson(COMMANDS, KEY, CONTRACT_JSON);

        await().atMost(LIMIT).untilAsserted(() -> assertThat(handler.texts).containsExactly(CONTENT));
        assertThat(messaging.deadLetters(COMMANDS)).isEmpty();
    }

    @Test
    void keepsProtectedContentOutOfTheDeadLettersAndOfTheLog(CapturedOutput output) {
        handler.behavior = number -> {
            throw new IllegalStateException(CONTENT);
        };

        messaging.publish(COMMANDS, Message.of(COMMAND, KEY, Map.of("text", CONTENT)));

        assertThat(messaging.awaitDeadLetters(COMMANDS, 1)).singleElement().satisfies(message ->
                assertThat(message.body()).contains(COMMAND, "ciphertext").doesNotContain(CONTENT));
        assertThat(output).contains(IllegalStateException.class.getName()).doesNotContain(CONTENT);
    }

    @Test
    void refusesAnOpenMessageInAProtectedTopic(CapturedOutput output) {
        messaging.publishJson(MessageTopic.commands(COMMANDS.name()), KEY, CONTRACT_JSON);

        assertThat(messaging.awaitDeadLetters(COMMANDS, 1)).hasSize(1);
        assertThat(handler.texts).isEmpty();
        assertThat(output).doesNotContain(CONTENT);
    }

    private void publish(int number) {
        messaging.publish(EVENTS, Message.of(EVENT, KEY, Map.of("number", number)));
    }

    private void awaitNumbers(Integer... numbers) {
        await().atMost(LIMIT).untilAsserted(() -> assertThat(handler.numbers).containsExactly(numbers));
    }

    private static byte[] bodyOf(PublishedMessage message) {
        return message.envelope().toString().getBytes();
    }

    record Changed(@NotNull Integer number) {
    }

    record Email(@NotNull String text) {
    }

    static class Handler {

        private final List<Integer> numbers = new CopyOnWriteArrayList<>();
        private final List<String> texts = new CopyOnWriteArrayList<>();
        private final MessagePublisher publisher;
        private volatile IntConsumer behavior = number -> { };

        Handler(MessagePublisher publisher) {
            this.publisher = publisher;
        }

        void change(ReceivedMessage<Changed> message) {
            numbers.add(message.payload().number());
            behavior.accept(message.payload().number());
            publisher.publish(RESULTS, Message.of(RESULT, KEY, Map.of()));
        }

        void send(ReceivedMessage<Email> message) {
            texts.add(message.payload().text());
            behavior.accept(0);
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        Handler handler(MessagePublisher publisher) {
            return new Handler(publisher);
        }

        @Bean
        MessageConsumer affiliations(Handler handler) {
            return MessageConsumer.of(EVENTS)
                    .on(EVENT, Changed.class, handler::change)
                    .retry(RETRY_DELAY, RETRY_DELAY);
        }

        @Bean
        MessageConsumer emails(Handler handler) {
            return MessageConsumer.of(COMMANDS)
                    .on(COMMAND, Email.class, handler::send)
                    .retry(RETRY_DELAY);
        }

        @Bean
        TopicDeclaration emailTopic() {
            return TopicDeclaration.of(COMMANDS).withRetention(Duration.ofHours(24));
        }

        @Bean
        TopicDeclaration resultTopic() {
            return TopicDeclaration.of(RESULTS);
        }
    }
}
