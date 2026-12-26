package org.minervascholar.starter.messaging;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

@JsonPropertyOrder({"eventId", "eventType", "occurredAt", "producer", "correlationId", "payload"})
record MessageEnvelope(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        String producer,
        String correlationId,
        JsonNode payload
) {
}
