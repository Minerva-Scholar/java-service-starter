package org.minervascholar.starter.messaging;

public interface OutboxPublisher {

    void publish(MessageTopic topic, Message message);
}
