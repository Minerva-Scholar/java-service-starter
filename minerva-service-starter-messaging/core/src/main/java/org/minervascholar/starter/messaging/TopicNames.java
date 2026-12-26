package org.minervascholar.starter.messaging;

public class TopicNames {

    private final String prefix;

    public TopicNames(String prefix) {
        this.prefix = prefix.isEmpty() ? "" : prefix + ".";
    }

    public String onServer(MessageTopic topic) {
        return prefix + topic.name();
    }
}
