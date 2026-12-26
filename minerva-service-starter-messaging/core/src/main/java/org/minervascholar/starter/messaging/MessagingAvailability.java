package org.minervascholar.starter.messaging;

public interface MessagingAvailability {

    void requireAvailable(MessageTopic topic);
}
