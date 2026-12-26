package org.minervascholar.starter.messaging;

public class TopicNames {

    private final String prefix;
    private final String service;

    public TopicNames(String prefix, String service) {
        this.prefix = prefix.isEmpty() ? "" : prefix + ".";
        this.service = service;
    }

    public String onServer(MessageTopic topic) {
        return prefix + topic.name();
    }

    public String consumerOnServer() {
        return prefix + service;
    }

    public String deadLetterOnServer(MessageTopic topic) {
        return onServer(topic) + "." + service + ".dlt";
    }
}
