package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.messaging.MessagingProperties.ConsumerProperties;
import org.minervascholar.starter.messaging.MessagingProperties.OutboxProperties;
import org.minervascholar.starter.messaging.MessagingProperties.ProcessedMessagesProperties;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;

class MessagingPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class, MessagingAutoConfiguration.class))
            .withBean(MessageTransport.class, () -> (topic, key, body) -> { })
            .withPropertyValues("spring.application.name=people");

    @Test
    void usesTheDefaults() {
        runner.run(context -> assertThat(context.getBean(MessagingProperties.class))
                .isEqualTo(new MessagingProperties(
                        "", Duration.ofSeconds(5), new ConsumerProperties(true, 1),
                        new OutboxProperties(false, Duration.ofSeconds(1)), new ProcessedMessagesProperties(false), Map.of()
                )));
    }

    @Test
    void treatsABlankPrefixAsNone() {
        runner.withPropertyValues("minerva.messaging.topic-prefix= ").run(context ->
                assertThat(context.getBean(MessagingProperties.class).topicPrefix()).isEmpty());
    }

    @Test
    void explainsWhyNoMessageCouldBeHandled() {
        runner.withPropertyValues("minerva.messaging.consumer.concurrency=0").run(context ->
                assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("minerva.messaging.consumer.concurrency must be at least 1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "minerva.messaging.topic-prefix=inst.a",
            "minerva.messaging.topic-prefix=InstA",
            "minerva.messaging.publish-timeout=500ms",
            "minerva.messaging.outbox.poll-interval=0s"
    })
    void refusesInvalidValues(String property) {
        runner.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
    }
}
