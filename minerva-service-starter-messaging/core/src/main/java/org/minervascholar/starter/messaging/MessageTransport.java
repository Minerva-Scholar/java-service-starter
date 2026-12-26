package org.minervascholar.starter.messaging;

public interface MessageTransport {

    void send(MessageTopic topic, String key, byte[] body);
}
