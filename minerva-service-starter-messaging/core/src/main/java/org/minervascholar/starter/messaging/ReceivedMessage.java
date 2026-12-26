package org.minervascholar.starter.messaging;

import java.time.Instant;
import java.util.UUID;

public record ReceivedMessage<T>(
        UUID eventId,
        Instant occurredAt,
        String producer,
        String correlationId,
        String key,
        T payload
) {

    // O payload pode ter dados sensíveis e não aparece quando a mensagem vai para um log.
    @Override
    public String toString() {
        return "ReceivedMessage[eventId=" + eventId + ", occurredAt=" + occurredAt + ", producer=" + producer
                + ", correlationId=" + correlationId + ", key=" + key + "]";
    }
}
