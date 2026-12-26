package org.minervascholar.starter.messaging;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class EnvelopeReader {

    private static final Pattern UUID_FORMAT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private final PayloadProtection payloadProtection;
    private final Validator validator;
    private final JsonMapper jsonMapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    EnvelopeReader(PayloadProtection payloadProtection, Validator validator) {
        this.payloadProtection = payloadProtection;
        this.validator = validator;
    }

    JsonNode parse(byte[] body) {
        try {
            JsonNode envelope = jsonMapper.readTree(body == null ? new byte[0] : body);
            if (envelope.isObject()) {
                return envelope;
            }
        } catch (JacksonException exception) {
            throw new InvalidReceivedMessageException("The message is not valid JSON");
        }
        throw new InvalidReceivedMessageException("The message is not a JSON object");
    }

    String text(JsonNode envelope, String field) {
        JsonNode value = envelope.path(field);
        if (!value.isString() || value.asString().isBlank() || hasControlCharacter(value.asString())) {
            throw invalidField(field);
        }
        return value.asString();
    }

    UUID eventId(JsonNode envelope) {
        String eventId = text(envelope, "eventId");
        if (!UUID_FORMAT.matcher(eventId).matches()) {
            throw invalidField("eventId");
        }
        return UUID.fromString(eventId);
    }

    <T> ReceivedMessage<T> read(MessageTopic topic, JsonNode envelope, String key, Class<T> payloadType) {
        if (key == null || key.isBlank()) {
            throw new InvalidReceivedMessageException("The message has no key");
        }
        return new ReceivedMessage<>(
                eventId(envelope),
                occurredAt(envelope),
                text(envelope, "producer"),
                text(envelope, "correlationId"),
                key,
                payload(topic, envelope, payloadType)
        );
    }

    private Instant occurredAt(JsonNode envelope) {
        try {
            return Instant.parse(text(envelope, "occurredAt"));
        } catch (DateTimeParseException exception) {
            throw invalidField("occurredAt");
        }
    }

    private <T> T payload(MessageTopic topic, JsonNode envelope, Class<T> payloadType) {
        JsonNode content = envelope.path("payload");
        if (!content.isObject()) {
            throw invalidField("payload");
        }
        // Os valores são os do envelope, sem conversão: outra grafia do mesmo UUID mudaria o dado autenticado.
        JsonNode revealed = payloadProtection.reveal(
                topic, text(envelope, "eventId"), text(envelope, "eventType"), content
        );
        T payload = convert(revealed, payloadType);
        requireValid(topic, payload);
        return payload;
    }

    private <T> T convert(JsonNode content, Class<T> payloadType) {
        try {
            return jsonMapper.treeToValue(content, payloadType);
        } catch (RuntimeException exception) {
            throw new InvalidReceivedMessageException("The payload does not match " + payloadType.getSimpleName());
        }
    }

    private void requireValid(MessageTopic topic, Object payload) {
        Set<ConstraintViolation<Object>> violations = violations(payload);
        if (violations.isEmpty()) {
            return;
        }
        // O caminho pode citar a chave de um mapa, que é conteúdo.
        String fields = topic.isProtected() ? "" : violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .distinct()
                .sorted()
                .collect(Collectors.joining(", ", ": ", ""));
        throw new InvalidReceivedMessageException("The payload has invalid fields" + fields);
    }

    // Uma regra do contrato pode falhar com um campo ausente, e a causa pode citar o conteúdo.
    private Set<ConstraintViolation<Object>> violations(Object payload) {
        try {
            return validator.validate(payload);
        } catch (RuntimeException exception) {
            throw new InvalidReceivedMessageException(
                    "The payload could not be validated as " + payload.getClass().getSimpleName()
            );
        }
    }

    private static boolean hasControlCharacter(String text) {
        return text.chars().anyMatch(Character::isISOControl);
    }

    private static InvalidReceivedMessageException invalidField(String field) {
        return new InvalidReceivedMessageException("Field '" + field + "' is missing or invalid");
    }
}
