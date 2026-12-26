package org.minervascholar.starter.messaging;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MessageConsumers {

    private final List<MessageConsumer> all;

    public MessageConsumers(List<MessageConsumer> consumers) {
        Set<String> topics = new HashSet<>();
        for (MessageConsumer consumer : consumers) {
            if (!topics.add(consumer.topic().name())) {
                throw new IllegalStateException("Topic '" + consumer.topic() + "' has more than one MessageConsumer.");
            }
            if (consumer.handlesNothing()) {
                throw new IllegalStateException("The MessageConsumer of topic '" + consumer.topic() + "' handles nothing.");
            }
        }
        this.all = List.copyOf(consumers);
    }

    public List<MessageConsumer> all() {
        return all;
    }
}
