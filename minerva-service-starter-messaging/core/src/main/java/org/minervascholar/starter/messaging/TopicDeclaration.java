package org.minervascholar.starter.messaging;

import java.time.Duration;

public final class TopicDeclaration {

    public static final int DEFAULT_PARALLELISM = 3;
    public static final Duration DEFAULT_RETENTION = Duration.ofDays(7);

    private final MessageTopic topic;
    private final int parallelism;
    private final Duration retention;

    private TopicDeclaration(MessageTopic topic, int parallelism, Duration retention) {
        if (parallelism < 1) {
            throw new IllegalArgumentException("Topic '" + topic + "' must have a parallelism of at least 1.");
        }
        if (retention.toMillis() < 1) {
            throw new IllegalArgumentException("Topic '" + topic + "' must have a positive retention.");
        }
        this.topic = topic;
        this.parallelism = parallelism;
        this.retention = retention;
    }

    public static TopicDeclaration of(MessageTopic topic) {
        return new TopicDeclaration(topic, DEFAULT_PARALLELISM, DEFAULT_RETENTION);
    }

    public TopicDeclaration withParallelism(int parallelism) {
        return new TopicDeclaration(topic, parallelism, retention);
    }

    public TopicDeclaration withRetention(Duration retention) {
        return new TopicDeclaration(topic, parallelism, retention);
    }

    public MessageTopic topic() {
        return topic;
    }

    public int parallelism() {
        return parallelism;
    }

    public Duration retention() {
        return retention;
    }
}
