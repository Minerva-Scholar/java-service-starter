package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.minervascholar.starter.messaging.MessagingProperties.TopicSecretKeys;
import org.minervascholar.starter.messaging.ProcessingResult.Completed;
import org.minervascholar.starter.messaging.ProcessingResult.DeadLetter;
import org.minervascholar.starter.messaging.ProcessingResult.RetryAfter;
import org.minervascholar.starter.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(OutputCaptureExtension.class)
class MessageProcessorTest {

    private static final MessageTopic EVENTS = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic COMMANDS = MessageTopic.commands("notification.email.v1");
    private static final MessageTopic PROTECTED = COMMANDS.protectedContent();
    private static final String EVENT = "people.affiliation.activated";
    private static final String UNKNOWN_EVENT = "people.affiliation.archived";
    private static final String COMMAND = "notification.email.send";
    private static final String UNKNOWN_COMMAND = "notification.email.cancel";
    private static final String KEY = "7";
    private static final String EVENT_ID = "3f0c8f0e-5a55-4c0c-9a53-0c9b5a1f7d21";
    private static final String CORRELATION_ID = "request-1";
    private static final String OCCURRED_AT = "2026-12-22T19:36:58Z";
    private static final String SECRET = "temporary-password";
    private static final String KEY_ID = "2026-12";
    private static final String SECRET_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private final List<ReceivedMessage<Payload>> handled = new ArrayList<>();
    private final PayloadProtection protection = new PayloadProtection(Map.of(
            PROTECTED.name(), new TopicSecretKeys(KEY_ID, List.of(KEY_ID + "=" + SECRET_KEY))
    ));
    private final MessageProcessor protecting = new MessageProcessor(protection, VALIDATOR);
    private final MessageProcessor processor = new MessageProcessor(new PayloadProtection(Map.of()), VALIDATOR);

    @Test
    void deliversTheMessageWithTheRequestIdOfTheOrigin() {
        List<String> requestIds = new ArrayList<>();
        MessageConsumer consumer = MessageConsumer.of(EVENTS).on(EVENT, Payload.class, message -> {
            handled.add(message);
            requestIds.add(MDC.get(RequestIdFilter.MDC_REQUEST_ID));
        });

        assertThat(attempt(consumer, envelope(EVENT).put("futureField", "ignored"))).isInstanceOf(Completed.class);

        assertThat(handled).containsExactly(new ReceivedMessage<>(
                UUID.fromString(EVENT_ID), Instant.parse(OCCURRED_AT), "people", CORRELATION_ID, KEY, new Payload(SECRET)
        ));
        assertThat(handled.getFirst().toString()).contains(EVENT_ID).doesNotContain(SECRET);
        assertThat(requestIds).containsExactly(CORRELATION_ID);
        assertThat(MDC.get(RequestIdFilter.MDC_REQUEST_ID)).isNull();
    }

    @Test
    void ignoresAnUnknownEventAndRefusesAnUnknownCommand() {
        assertThat(attempt(recording(EVENTS, EVENT), envelope(UNKNOWN_EVENT))).isInstanceOf(Completed.class);
        assertDeadLetter(attempt(recording(COMMANDS, COMMAND), envelope(UNKNOWN_COMMAND)), UNKNOWN_COMMAND);
        assertDeadLetter(attempt(recording(COMMANDS, COMMAND), envelope(EVENT)), "does not belong");
        assertThat(handled).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("invalidMessages")
    void refusesAnInvalidMessageWithoutShowingIt(String body, String reason, CapturedOutput output) {
        ProcessingResult result = processor
                .start(recording(EVENTS, EVENT), KEY, body == null ? null : body.getBytes(StandardCharsets.UTF_8))
                .attempt();

        assertDeadLetter(result, reason);
        assertThat(handled).isEmpty();
        assertThat(output).contains("ERROR", EVENTS.name(), reason).doesNotContain(SECRET);
    }

    static Stream<Arguments> invalidMessages() {
        return Stream.of(
                Arguments.of(null, "not a JSON object"),
                Arguments.of(SECRET, "not valid JSON"),
                Arguments.of("[\"" + SECRET + "\"]", "not a JSON object"),
                Arguments.of(without("eventType"), "eventType"),
                Arguments.of(without("eventId"), "eventId"),
                Arguments.of(with("eventId", SECRET), "eventId"),
                Arguments.of(without("occurredAt"), "occurredAt"),
                Arguments.of(with("occurredAt", SECRET), "occurredAt"),
                Arguments.of(without("producer"), "producer"),
                Arguments.of(without("correlationId"), "correlationId"),
                Arguments.of(with("correlationId", "request\r\n" + SECRET), "correlationId"),
                Arguments.of(without("payload"), "payload"),
                Arguments.of(with("payload", SECRET), "payload"),
                Arguments.of(envelope(EVENT).set("payload", JSON.createObjectNode()).toString(), "value"),
                Arguments.of(
                        envelope(EVENT).set("payload", JSON.readTree("{\"value\":[\"" + SECRET + "\"]}")).toString(),
                        "Payload"
                )
        );
    }

    @Test
    void refusesAPayloadWhoseValidationFails(CapturedOutput output) {
        MessageConsumer open = MessageConsumer.of(EVENTS).on(EVENT, WithRule.class, message -> { });
        MessageConsumer closed = MessageConsumer.of(PROTECTED).on(COMMAND, WithRule.class, message -> { });
        byte[] body = bytes(protectedEnvelope(EVENT_ID, "{\"value\":\"" + SECRET + "\"}"));

        assertDeadLetter(attempt(open, envelope(EVENT)), "could not be validated");
        assertDeadLetter(protecting.start(closed, KEY, body).attempt(), "could not be validated");
        assertThat(output).doesNotContain(SECRET);
    }

    @Test
    void givesUpOfAMessageThatCannotBeReadForAnUnexpectedReason(CapturedOutput output) {
        Validator failing = mock(Validator.class);
        when(failing.validate(any())).thenThrow(new StackOverflowError(SECRET));
        MessageProcessing processing = new MessageProcessor(protection, failing).start(
                recording(PROTECTED, COMMAND).retry(Duration.ofMillis(1)),
                KEY,
                bytes(protectedEnvelope(EVENT_ID, "{\"value\":\"" + SECRET + "\"}"))
        );

        assertThat(processing.attempt()).isInstanceOf(RetryAfter.class);
        assertDeadLetter(processing.attempt(), StackOverflowError.class.getName());
        assertThat(output).doesNotContain(SECRET);
    }

    @Test
    void namesTheMessageEvenWithoutAnEventType(CapturedOutput output) {
        ObjectNode envelope = envelope(EVENT);
        envelope.remove("eventType");

        assertDeadLetter(attempt(recording(EVENTS, EVENT), envelope), "eventType");
        assertThat(output).contains(EVENT_ID);
    }

    @Test
    void refusesAMessageWithoutAKey() {
        MessageConsumer consumer = recording(EVENTS, EVENT);

        assertDeadLetter(processor.start(consumer, null, bytes(envelope(EVENT))).attempt(), "no key");
    }

    @Test
    void waitsLongerOnEachAttemptAndGivesUpAfterTheFifth() {
        List<Exception> failures = List.of(
                new IllegalStateException("a"), new IllegalArgumentException("b"), new java.io.IOException("c"),
                new IllegalStateException("d"), new IllegalStateException("last")
        );
        List<Integer> attempts = new ArrayList<>();
        MessageProcessing processing = processor.start(MessageConsumer.of(EVENTS).on(EVENT, Payload.class, message -> {
            attempts.add(attempts.size());
            throw failures.get(attempts.getLast());
        }), KEY, bytes(envelope(EVENT)));

        for (int seconds : List.of(2, 4, 8, 16)) {
            assertThat(processing.attempt()).isEqualTo(new RetryAfter(Duration.ofSeconds(seconds)));
        }
        assertDeadLetter(processing.attempt(), "Failed 5 times: java.lang.IllegalStateException: last");
    }

    @Test
    void doesNotCountTheAttemptsThatWerePostponed() {
        Duration delay = Duration.ofMinutes(1);
        List<Integer> attempts = new ArrayList<>();
        MessageProcessing processing = processor.start(MessageConsumer.of(EVENTS).on(EVENT, Payload.class, message -> {
            attempts.add(attempts.size());
            if (attempts.size() % 2 == 1) {
                throw new RetryLaterException("provider is down", delay);
            }
            throw new AssertionError("counted");
        }).retry(Duration.ofMillis(1)), KEY, bytes(envelope(EVENT)));

        assertThat(processing.attempt()).isEqualTo(new RetryAfter(delay));
        assertThat(processing.attempt()).isEqualTo(new RetryAfter(Duration.ofMillis(1)));
        assertThat(processing.attempt()).isEqualTo(new RetryAfter(delay));
        assertDeadLetter(processing.attempt(), "Failed 2 times");
    }

    @Test
    void triesOnceWithoutRetryDelays() {
        MessageConsumer consumer = MessageConsumer.of(EVENTS).on(EVENT, Payload.class, message -> {
            throw new IllegalStateException("failed");
        }).retry();

        assertDeadLetter(attempt(consumer, envelope(EVENT)), "failed");
    }

    @Test
    void sendsARejectedMessageStraightToTheDeadLetters() {
        MessageConsumer consumer = MessageConsumer.of(EVENTS).on(EVENT, Payload.class, message -> {
            throw new RejectedMessageException("address refused");
        });

        assertDeadLetter(attempt(consumer, envelope(EVENT)), "address refused");
    }

    @Test
    void opensAProtectedMessageWhateverTheSpellingOfItsId() {
        String eventId = EVENT_ID.toUpperCase();

        ProcessingResult result = protecting
                .start(recording(PROTECTED, COMMAND), KEY,
                        bytes(protectedEnvelope(eventId, "{\"value\":\"" + SECRET + "\"}")))
                .attempt();

        assertThat(result).isInstanceOf(Completed.class);
        assertThat(handled).singleElement().satisfies(message -> {
            assertThat(message.payload().value()).isEqualTo(SECRET);
            assertThat(message.eventId()).isEqualTo(UUID.fromString(EVENT_ID));
        });
    }

    @Test
    void neverShowsTheContentOfAProtectedTopic(CapturedOutput output) {
        MessageConsumer failing = MessageConsumer.of(PROTECTED).on(COMMAND, Payload.class, message -> {
            throw new IllegalStateException(message.payload().value(), new IllegalStateException(SECRET));
        }).retry(Duration.ofMillis(1));
        MessageConsumer rejecting = MessageConsumer.of(PROTECTED).on(COMMAND, Payload.class, message -> {
            throw new RejectedMessageException(SECRET);
        });
        MessageConsumer postponing = MessageConsumer.of(PROTECTED).on(COMMAND, Payload.class, message -> {
            throw new RetryLaterException(SECRET, Duration.ofSeconds(1));
        });
        MessageConsumer withMap = MessageConsumer.of(PROTECTED).on(COMMAND, WithMap.class, message -> { });
        byte[] body = bytes(protectedEnvelope(EVENT_ID, "{\"value\":\"" + SECRET + "\"}"));

        MessageProcessing processing = protecting.start(failing, KEY, body);
        assertThat(processing.attempt()).isInstanceOf(RetryAfter.class);
        List<ProcessingResult> refused = List.of(
                processing.attempt(),
                protecting.start(rejecting, KEY, body).attempt(),
                protecting.start(recording(PROTECTED, COMMAND), KEY, bytes(envelope(COMMAND))).attempt(),
                protecting.start(recording(PROTECTED, COMMAND), KEY,
                        bytes(protectedEnvelope(EVENT_ID, "{\"value\":[\"" + SECRET + "\"]}"))).attempt(),
                protecting.start(withMap, KEY,
                        bytes(protectedEnvelope(EVENT_ID, "{\"values\":{\"" + SECRET + "\":null}}"))).attempt()
        );
        protecting.start(postponing, KEY, body).attempt();

        assertThat(refused).allSatisfy(result -> assertThat(result).isInstanceOfSatisfying(
                DeadLetter.class, deadLetter -> assertThat(deadLetter.reason()).isNotBlank().doesNotContain(SECRET)));
        assertThat(output).contains(IllegalStateException.class.getName(), EVENT_ID).doesNotContain(SECRET);
    }

    @Test
    void limitsTheSizeOfTheReason() {
        MessageConsumer consumer = MessageConsumer.of(EVENTS).on(EVENT, Payload.class, message -> {
            throw new RejectedMessageException("x".repeat(100_000));
        });

        assertThat(attempt(consumer, envelope(EVENT))).isInstanceOfSatisfying(
                DeadLetter.class, deadLetter -> assertThat(deadLetter.reason()).hasSize(500));
    }

    @Test
    void refusesAWrongDeclaration() {
        MessageConsumer consumer = recording(EVENTS, EVENT);

        assertThatIllegalArgumentException().isThrownBy(() -> consumer.on(EVENT, Payload.class, message -> { }));
        assertThatIllegalArgumentException().isThrownBy(() -> consumer.on(COMMAND, Payload.class, message -> { }));
        assertThatIllegalArgumentException().isThrownBy(() -> consumer.retry(Duration.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> new RetryLaterException("x", Duration.ZERO));
    }

    private MessageConsumer recording(MessageTopic topic, String eventType) {
        return MessageConsumer.of(topic).on(eventType, Payload.class, handled::add);
    }

    private ProcessingResult attempt(MessageConsumer consumer, ObjectNode envelope) {
        return processor.start(consumer, KEY, bytes(envelope)).attempt();
    }

    private ObjectNode protectedEnvelope(String eventId, String payload) {
        return envelope(COMMAND)
                .put("eventId", eventId)
                .set("payload", protection.protect(PROTECTED, eventId, COMMAND, JSON.readTree(payload)));
    }

    private static void assertDeadLetter(ProcessingResult result, String reason) {
        assertThat(result).isInstanceOfSatisfying(DeadLetter.class, deadLetter ->
                assertThat(deadLetter.reason()).contains(reason).doesNotContain(SECRET));
    }

    private static ObjectNode envelope(String eventType) {
        ObjectNode envelope = JSON.createObjectNode()
                .put("eventId", EVENT_ID)
                .put("eventType", eventType)
                .put("occurredAt", OCCURRED_AT)
                .put("producer", "people")
                .put("correlationId", CORRELATION_ID);
        envelope.putObject("payload").put("value", SECRET).put("futureField", 1);
        return envelope;
    }

    private static String with(String field, String value) {
        return envelope(EVENT).put(field, value).toString();
    }

    private static String without(String field) {
        ObjectNode envelope = envelope(EVENT);
        envelope.remove(field);
        return envelope.toString();
    }

    private static byte[] bytes(ObjectNode envelope) {
        return envelope.toString().getBytes(StandardCharsets.UTF_8);
    }

    record Payload(@NotNull String value) {
    }

    record WithRule(String value) {

        @AssertTrue
        boolean isNumber() {
            return Integer.parseInt(value) > 0;
        }
    }

    record WithMap(Map<String, @NotNull String> values) {
    }
}
