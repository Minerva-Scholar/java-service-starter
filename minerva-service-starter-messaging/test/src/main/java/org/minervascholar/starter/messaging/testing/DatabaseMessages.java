package org.minervascholar.starter.messaging.testing;

import java.util.Optional;
import org.minervascholar.starter.messaging.JdbcOutbox;
import org.minervascholar.starter.messaging.JdbcProcessedMessages;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.OutboxPublication;

record DatabaseMessages(
        Optional<JdbcOutbox> outbox,
        Optional<OutboxPublication> publication,
        Optional<JdbcProcessedMessages> processedMessages
) implements StoredMessages {

    @Override
    public boolean hasPending(MessageTopic topic) {
        return outbox.map(messages -> messages.hasPending(topic)).orElse(false);
    }

    @Override
    public void clear() {
        publication.ifPresent(OutboxPublication::clear);
        processedMessages.ifPresent(JdbcProcessedMessages::clear);
    }
}
