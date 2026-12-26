package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessageTransport;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class KafkaMessagingAutoConfigurationTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final Message MESSAGE = Message.of("people.affiliation.activated", "7", Map.of("personId", 7));

    private final List<String> sentByAnotherTool = new ArrayList<>();
    private final WebApplicationContextRunner service = new WebApplicationContextRunner()
            .withUserConfiguration(ServiceConfiguration.class)
            .withPropertyValues("spring.application.name=people");

    @Test
    void usesKafkaByDefault() {
        service.run(context -> assertThat(context).getBean(MessageTransport.class)
                .isInstanceOf(KafkaMessageTransport.class));
    }

    @Test
    void givesPlaceToAnotherToolWhenTurnedOff() {
        service.withPropertyValues("spring.autoconfigure.exclude=" + KafkaMessagingAutoConfiguration.class.getName())
                .withBean(MessageTransport.class, () -> (topic, key, body) -> sentByAnotherTool.add(topic.name()))
                .run(context -> {
                    context.getBean(MessagePublisher.class).publish(TOPIC, MESSAGE);

                    assertThat(sentByAnotherTool).containsExactly(TOPIC.name());
                    assertThat(context).doesNotHaveBean(KafkaConnection.class);
                    assertThat(context).doesNotHaveBean(KafkaTopicInitializer.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class ServiceConfiguration {
    }
}
