package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.MessagingProperties.TopicSecretKeys;
import org.minervascholar.starter.web.RequestIdFilter;
import org.slf4j.MDC;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.json.JsonMapper;

class EnvelopeSerializerTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String EVENT_TYPE = "people.affiliation.activated";
    private static final String KEY = "7";
    private static final String CORRELATION_ID = "b7a1d9c2-6f0e-4b8b-8a55-2f7e6f3c9d10";
    private static final String SECRET = "secret-value";
    private static final String KEY_ID = "2026-12";
    private static final String SECRET_KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final Message MESSAGE = new Message(
            UUID.fromString("3f0c8f0e-5a55-4c0c-9a53-0c9b5a1f7d21"),
            EVENT_TYPE,
            Instant.parse("2026-12-22T19:36:58Z"),
            KEY,
            new Activated(42L, 7L, 3L)
    );

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final EnvelopeSerializer serializer = new EnvelopeSerializer("people", new PayloadProtection(Map.of()));

    @AfterEach
    void clearRequestId() {
        MDC.remove(RequestIdFilter.MDC_REQUEST_ID);
    }

    @Test
    void writesTheEnvelopeOfTheContract() throws Exception {
        MDC.put(RequestIdFilter.MDC_REQUEST_ID, CORRELATION_ID);

        JsonNode expected;
        try (var example = getClass().getResourceAsStream(
                "/contracts/people.affiliation.v1/people.affiliation.activated.json")) {
            expected = jsonMapper.readTree(example);
        }
        assertThat(jsonMapper.readTree(serializer.serialize(TOPIC, MESSAGE))).isEqualTo(expected);
    }

    @Test
    void generatesACorrelationIdWithoutARequest() {
        String first = correlationId();
        String second = correlationId();

        assertThat(UUID.fromString(first)).isNotEqualTo(UUID.fromString(second));
    }

    @Test
    void keepsTheEventIdWhenKeyAndPayloadChange() {
        Message other = MESSAGE.withKey("42").withPayload(new Other("x"));

        assertThat(other.eventId()).isEqualTo(MESSAGE.eventId());
        assertThat(other.occurredAt()).isEqualTo(MESSAGE.occurredAt());
        assertThat(other.key()).isEqualTo("42");
    }

    @Test
    void refusesAnEventTypeOfAnotherTopic() {
        assertInvalid(new Message(MESSAGE.eventId(), "people.person.created", MESSAGE.occurredAt(), KEY, MESSAGE.payload()));
    }

    @Test
    void refusesAPayloadThatIsNotAnObject() {
        assertInvalid(MESSAGE.withPayload("text"));
        assertInvalid(MESSAGE.withPayload(List.of(1, 2)));
    }

    @Test
    void refusesAMessageAboveTheLimit() {
        int overhead = serializer.serialize(TOPIC, MESSAGE.withPayload(new Other(""))).length + KEY.length();
        int largestValue = EnvelopeSerializer.MAX_MESSAGE_BYTES - overhead;

        assertThat(serializer.serialize(TOPIC, MESSAGE.withPayload(new Other("x".repeat(largestValue)))))
                .hasSize(EnvelopeSerializer.MAX_MESSAGE_BYTES - KEY.length());
        assertInvalid(MESSAGE.withPayload(new Other("x".repeat(largestValue + 1))));
    }

    @Test
    void requiresEveryFieldOfTheMessage() {
        assertThatExceptionOfType(InvalidMessageException.class).isThrownBy(() -> Message.of(EVENT_TYPE, " ", MESSAGE.payload()));
        assertThatExceptionOfType(InvalidMessageException.class).isThrownBy(() -> Message.of(EVENT_TYPE, KEY, null));
        assertThatExceptionOfType(InvalidMessageException.class).isThrownBy(() -> Message.of(null, KEY, MESSAGE.payload()));
    }

    @Test
    void hidesThePayloadFromTheTextOfTheMessage() {
        assertThat(MESSAGE.withPayload(new Other(SECRET)).toString())
                .contains(MESSAGE.eventId().toString(), EVENT_TYPE)
                .doesNotContain(SECRET);
    }

    @Test
    void hidesTheContentOfAProtectedTopic() {
        PayloadProtection protection = new PayloadProtection(Map.of(
                TOPIC.name(), new TopicSecretKeys(KEY_ID, List.of(KEY_ID + "=" + SECRET_KEY))
        ));
        EnvelopeSerializer protecting = new EnvelopeSerializer("people", protection);

        String envelope = new String(
                protecting.serialize(TOPIC.protectedContent(), MESSAGE.withPayload(new Other(SECRET))), StandardCharsets.UTF_8
        );

        assertThat(envelope).contains(MESSAGE.eventId().toString(), EVENT_TYPE, KEY_ID).doesNotContain(SECRET);
        assertThat(protection.reveal(
                TOPIC.protectedContent(), MESSAGE.eventId().toString(), EVENT_TYPE, jsonMapper.readTree(envelope).get("payload")
        ).get("value").asString()).isEqualTo(SECRET);
        assertThat(List.of(new Broken(), new BrokenByItsSerializer())).allSatisfy(payload ->
                assertThatExceptionOfType(InvalidMessageException.class)
                        .isThrownBy(() -> protecting.serialize(TOPIC.protectedContent(), MESSAGE.withPayload(payload)))
                        .withNoCause()
                        .withMessageNotContaining(SECRET));
    }

    private String correlationId() {
        return jsonMapper.readTree(serializer.serialize(TOPIC, MESSAGE)).get("correlationId").asString();
    }

    private void assertInvalid(Message message) {
        assertThatExceptionOfType(InvalidMessageException.class).isThrownBy(() -> serializer.serialize(TOPIC, message));
    }

    private record Activated(Long affiliationId, Long personId, Long affiliationTypeId) {
    }

    private record Other(String value) {
    }

    @JsonSerialize(using = FailingSerializer.class)
    private record BrokenByItsSerializer() {
    }

    private static final class FailingSerializer extends ValueSerializer<BrokenByItsSerializer> {

        @Override
        public void serialize(BrokenByItsSerializer value, JsonGenerator generator, SerializationContext context) {
            throw new IllegalStateException(SECRET);
        }
    }

    private static final class Broken {

        public String getValue() {
            throw new IllegalStateException(SECRET);
        }
    }
}
