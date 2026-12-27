package org.minervascholar.starter.messaging;

import java.util.UUID;

record OutboxMessage(UUID eventId, String topic, String key, byte[] body) {
}
