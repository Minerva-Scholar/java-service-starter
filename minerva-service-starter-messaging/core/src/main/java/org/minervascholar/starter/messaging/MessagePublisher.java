package org.minervascholar.starter.messaging;

public interface MessagePublisher {

    void publish(MessageTopic topic, Message message);
}
