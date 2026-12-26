package org.minervascholar.starter.messaging.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "spring.application.name=" + MessagingIntegrationSupportTest.SERVICE)
@Import(MessagingIntegrationSupportTest.ServiceBean.class)
class MessagingIntegrationSupportTest extends AbstractPostgresMessagingIntegrationTest {

    static final String SERVICE = "people";

    private static final MessageTopic OWN_TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic OTHER_SERVICE_TOPIC = MessageTopic.events("spaces.room.v1");
    private static final String OWN_EVENT = "people.affiliation.activated";
    private static final String OTHER_SERVICE_EVENT = "spaces.room.created";
    private static final MessageTopic COMMANDS_OF_ANOTHER_SERVICE = MessageTopic.commands("notification.email.v1");
    private static final String COMMAND = "notification.email.send";
    private static final Duration PUBLICATION_DELAY = Duration.ofSeconds(1);
    private static final String KEY = "7";
    private static final Map<String, Object> PAYLOAD = Map.of("number", 1);
    private static final String CONTRACT_EVENT_ID = "3f0c1c1e-0000-4000-8000-000000000001";
    private static final String CONTRACT_JSON = """
            {"eventId": "%s", "eventType": "%s", "payload": {"number": 1}}
            """.formatted(CONTRACT_EVENT_ID, OTHER_SERVICE_EVENT);
    private static final String SELECT_ONE_SQL = "SELECT 1";
    private static final String PREFIX_PROPERTY = "minerva.messaging.topic-prefix";

    @Autowired
    private MessagePublisher publisher;

    @Autowired
    private Environment environment;

    @Autowired
    private ServiceBean serviceBean;

    @RepeatedTest(2)
    void seesOnlyTheMessagesOfTheCurrentTest() {
        assertThat(messaging.messages(OWN_TOPIC)).isEmpty();

        publisher.publish(OWN_TOPIC, Message.of(OWN_EVENT, KEY, PAYLOAD));

        assertThat(messaging.awaitMessages(OWN_TOPIC, 1)).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo(KEY);
            assertThat(message.eventType()).isEqualTo(OWN_EVENT);
            assertThat(message.producer()).isEqualTo(SERVICE);
            assertThat(message.payload().get("number").asInt()).isEqualTo(1);
        });
    }

    @Test
    void publishesInATopicOfAnotherService() {
        Message message = Message.of(OTHER_SERVICE_EVENT, KEY, PAYLOAD);

        messaging.publish(OTHER_SERVICE_TOPIC, message);
        messaging.publishJson(OTHER_SERVICE_TOPIC, KEY, CONTRACT_JSON);

        assertThat(messaging.awaitMessages(OTHER_SERVICE_TOPIC, 2))
                .extracting(PublishedMessage::eventId)
                .containsExactly(message.eventId().toString(), CONTRACT_EVENT_ID);
    }

    @Test
    void letsTheServicePublishInATopicItDoesNotDeclare() {
        messaging.createTopic(COMMANDS_OF_ANOTHER_SERVICE);

        assertThat(messaging.messages(COMMANDS_OF_ANOTHER_SERVICE)).isEmpty();
        publisher.publish(COMMANDS_OF_ANOTHER_SERVICE, Message.of(COMMAND, KEY, PAYLOAD));

        assertThat(messaging.awaitMessages(COMMANDS_OF_ANOTHER_SERVICE, 1))
                .extracting(PublishedMessage::eventType)
                .containsExactly(COMMAND);
    }

    @Test
    void waitsForAMessagePublishedLater() {
        CompletableFuture<Void> publication = CompletableFuture.runAsync(
                () -> publisher.publish(OWN_TOPIC, Message.of(OWN_EVENT, KEY, PAYLOAD)),
                CompletableFuture.delayedExecutor(PUBLICATION_DELAY.toMillis(), TimeUnit.MILLISECONDS)
        );

        assertThat(messaging.awaitMessages(OWN_TOPIC, 1)).hasSize(1);
        publication.join();
    }

    @Test
    void explainsWhichMessagesArrivedWhenOneIsMissing() {
        messaging.publish(OWN_TOPIC, Message.of(OWN_EVENT, KEY, PAYLOAD));

        assertThatExceptionOfType(AssertionError.class)
                .isThrownBy(() -> messaging.awaitMessages(OWN_TOPIC, 2))
                .withMessageContaining(OWN_TOPIC.name())
                .withMessageContaining("found 1")
                .withMessageContaining(OWN_EVENT);
    }

    @Test
    void separatesTheContextsThatShareTheServer() {
        Map<String, Object> otherContext = new HashMap<>();
        MessagingTestEnvironment.register((name, value) -> otherContext.put(name, value.get()));

        assertThat(otherContext).containsAllEntriesOf(MessagingTestEnvironment.server().connectionProperties());
        assertThat(otherContext.get(PREFIX_PROPERTY)).isNotEqualTo(environment.getProperty(PREFIX_PROPERTY));
    }

    @Test
    void offersTheDatabaseAndKeepsTheImportsOfTheService() {
        assertThat(jdbcTemplate.queryForObject(SELECT_ONE_SQL, Integer.class)).isEqualTo(1);
        assertThat(serviceBean).isNotNull();
    }

    static class ServiceBean {
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        TopicDeclaration ownTopic() {
            return TopicDeclaration.of(OWN_TOPIC);
        }
    }
}
