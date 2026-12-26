package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MessageConsumer {

    public static final List<Duration> DEFAULT_RETRY_DELAYS = List.of(
            Duration.ofSeconds(2), Duration.ofSeconds(4), Duration.ofSeconds(8), Duration.ofSeconds(16)
    );

    private final MessageTopic topic;
    private final Map<String, Handling<?>> handlings;
    private final List<Duration> retryDelays;

    private MessageConsumer(MessageTopic topic, Map<String, Handling<?>> handlings, List<Duration> retryDelays) {
        this.topic = topic;
        this.handlings = handlings;
        this.retryDelays = retryDelays;
    }

    public static MessageConsumer of(MessageTopic topic) {
        return new MessageConsumer(topic, Map.of(), DEFAULT_RETRY_DELAYS);
    }

    public <T> MessageConsumer on(String eventType, Class<T> payloadType, MessageHandler<T> handler) {
        if (!topic.accepts(eventType)) {
            throw new IllegalArgumentException(
                    "Event type '" + eventType + "' does not belong to topic '" + topic + "'."
            );
        }
        Map<String, Handling<?>> all = new LinkedHashMap<>(handlings);
        if (all.put(eventType, new Handling<>(payloadType, handler)) != null) {
            throw new IllegalArgumentException("Event type '" + eventType + "' is handled more than once.");
        }
        return new MessageConsumer(topic, all, retryDelays);
    }

    public MessageConsumer retry(Duration... delays) {
        for (Duration delay : delays) {
            if (!delay.isPositive()) {
                throw new IllegalArgumentException("The retry delays of topic '" + topic + "' must be positive.");
            }
        }
        return new MessageConsumer(topic, handlings, List.of(delays));
    }

    public MessageTopic topic() {
        return topic;
    }

    boolean handlesNothing() {
        return handlings.isEmpty();
    }

    Handling<?> handling(String eventType) {
        return handlings.get(eventType);
    }

    List<Duration> retryDelays() {
        return retryDelays;
    }

    record Handling<T>(Class<T> payloadType, MessageHandler<T> handler) {
    }
}
