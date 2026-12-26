package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.testing.AbstractMessagingIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {"spring.application.name=people", "minerva.messaging.consumer.enabled=false"})
class ConsumptionTurnedOffTest extends AbstractMessagingIntegrationTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String EVENT = "people.affiliation.changed";
    private static final String KEY = "7";
    private static final Duration OBSERVATION = Duration.ofSeconds(2);
    private static final List<String> HANDLED = new CopyOnWriteArrayList<>();

    @Autowired
    private MessagePublisher publisher;

    @Autowired
    private MessageConsumers consumers;

    @Test
    void publishesAndKeepsTheConsumersRegisteredWithoutReading() {
        publisher.publish(TOPIC, Message.of(EVENT, KEY, Map.of()));

        assertThat(messaging.messages(TOPIC)).hasSize(1);
        assertThat(messaging.deadLetters(TOPIC)).isEmpty();
        assertThat(consumers.all()).hasSize(1);
        await().during(OBSERVATION).atMost(OBSERVATION.multipliedBy(2)).until(HANDLED::isEmpty);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        TopicDeclaration topic() {
            return TopicDeclaration.of(TOPIC);
        }

        @Bean
        MessageConsumer consumer() {
            return MessageConsumer.of(TOPIC).on(EVENT, Map.class, message -> HANDLED.add(message.key()));
        }
    }
}
