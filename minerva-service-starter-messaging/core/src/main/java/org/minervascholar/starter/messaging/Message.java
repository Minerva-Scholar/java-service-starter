package org.minervascholar.starter.messaging;

import java.time.Instant;
import java.util.UUID;

public record Message(UUID eventId, String eventType, Instant occurredAt, String key, Object payload) {

    public Message {
        requirePresent(eventId, "eventId");
        requirePresent(eventType, "eventType");
        requirePresent(occurredAt, "occurredAt");
        requirePresent(key, "key");
        requirePresent(payload, "payload");
    }

    public static Message of(String eventType, String key, Object payload) {
        return new Message(UUID.randomUUID(), eventType, Instant.now(), key, payload);
    }

    public Message withOccurredAt(Instant occurredAt) {
        return new Message(eventId, eventType, occurredAt, key, payload);
    }

    public Message withKey(String key) {
        return new Message(eventId, eventType, occurredAt, key, payload);
    }

    public Message withPayload(Object payload) {
        return new Message(eventId, eventType, occurredAt, key, payload);
    }

    // O payload pode ter dados sensíveis e não aparece quando a mensagem vai para um log.
    @Override
    public String toString() {
        return "Message[eventId=" + eventId + ", eventType=" + eventType + ", occurredAt=" + occurredAt
                + ", key=" + key + "]";
    }

    private static void requirePresent(Object value, String field) {
        if (value == null || value instanceof String text && text.isBlank()) {
            throw new InvalidMessageException("Message field '" + field + "' is required.");
        }
    }
}
