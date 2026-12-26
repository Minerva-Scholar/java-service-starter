package org.minervascholar.starter.messaging;

@FunctionalInterface
public interface MessageHandler<T> {

    void handle(ReceivedMessage<T> message) throws Exception;
}
