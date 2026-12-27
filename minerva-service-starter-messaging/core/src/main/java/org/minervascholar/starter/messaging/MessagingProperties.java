package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "minerva.messaging")
public record MessagingProperties(
        @DefaultValue("") String topicPrefix,
        @DefaultValue("5s") Duration publishTimeout,
        @DefaultValue ConsumerProperties consumer,
        @DefaultValue OutboxProperties outbox,
        @DefaultValue ProcessedMessagesProperties processedMessages,
        @DefaultValue Map<String, TopicSecretKeys> secretKeys
) {

    private static final Pattern TOPIC_PREFIX = Pattern.compile("[a-z0-9][a-z0-9-]*");
    private static final Duration MIN_PUBLISH_TIMEOUT = Duration.ofSeconds(1);

    public MessagingProperties {
        topicPrefix = topicPrefix.trim();
        if (!topicPrefix.isEmpty() && !TOPIC_PREFIX.matcher(topicPrefix).matches()) {
            throw new IllegalArgumentException(
                    "minerva.messaging.topic-prefix accepts only lowercase letters, digits and hyphens."
            );
        }
        if (publishTimeout.compareTo(MIN_PUBLISH_TIMEOUT) < 0) {
            throw new IllegalArgumentException("minerva.messaging.publish-timeout must be at least 1 second.");
        }
    }

    public record ConsumerProperties(@DefaultValue("true") boolean enabled, @DefaultValue("1") int concurrency) {

        public ConsumerProperties {
            if (concurrency < 1) {
                throw new IllegalArgumentException("minerva.messaging.consumer.concurrency must be at least 1.");
            }
        }
    }

    public record OutboxProperties(@DefaultValue("false") boolean enabled, @DefaultValue("1s") Duration pollInterval) {

        public OutboxProperties {
            if (!pollInterval.isPositive()) {
                throw new IllegalArgumentException("minerva.messaging.outbox.poll-interval must be positive.");
            }
        }
    }

    public record ProcessedMessagesProperties(@DefaultValue("false") boolean enabled) {
    }

    // O conteúdo é validado fora daqui: no erro de uma propriedade, o Spring escreve o valor dela no log.
    public record TopicSecretKeys(@DefaultValue("") String current, @DefaultValue List<String> keys) {

        @Override
        public String toString() {
            return "TopicSecretKeys[" + keys.size() + " keys]";
        }
    }
}
