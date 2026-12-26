package org.minervascholar.starter.messaging.testing;

import java.util.List;
import java.util.Set;

public interface MessagingTestConnection extends AutoCloseable {

    boolean isReady(String topic);

    void createTopic(String topic);

    void send(String topic, String key, byte[] body);

    void startTest(Set<String> topics);

    List<StoredMessage> messagesOfTheTest(String topic);

    @Override
    void close();

    record StoredMessage(String key, String body) {
    }
}
