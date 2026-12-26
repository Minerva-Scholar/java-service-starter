package org.minervascholar.starter.messaging.testing;

import tools.jackson.databind.JsonNode;

public record PublishedMessage(String key, JsonNode envelope) {

    public String eventId() {
        return envelope.path("eventId").asString();
    }

    public String eventType() {
        return envelope.path("eventType").asString();
    }

    public String producer() {
        return envelope.path("producer").asString();
    }

    public String correlationId() {
        return envelope.path("correlationId").asString();
    }

    public JsonNode payload() {
        return envelope.path("payload");
    }
}
