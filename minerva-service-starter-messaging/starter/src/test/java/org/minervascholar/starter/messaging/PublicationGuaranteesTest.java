package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.testing.AbstractMessagingIntegrationTest;
import org.minervascholar.starter.messaging.testing.PublishedMessage;
import org.minervascholar.starter.web.RequestIdFilter;
import org.minervascholar.starter.web.ServiceUnavailableException;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

@TestPropertySource(properties = "spring.application.name=" + PublicationGuaranteesTest.SERVICE)
class PublicationGuaranteesTest extends AbstractMessagingIntegrationTest {

    static final String SERVICE = "people";

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic MISSING_TOPIC = MessageTopic.events("people.missing.v1");
    private static final String EVENT = "people.affiliation.changed";
    private static final String MISSING_TOPIC_EVENT = "people.missing.changed";
    private static final String KEY = "7";
    private static final String REQUEST_ID = "request-1";
    private static final String NUMBER = "number";
    private static final int KEYS = 5;
    private static final int MESSAGES = 50;
    private static final int ENVELOPE_BYTES = 600;

    @Autowired
    private MessagePublisher publisher;

    @Autowired
    private MessagingAvailability availability;

    @Test
    void publishesWithTheKeyAndTheRequestId() {
        MDC.put(RequestIdFilter.MDC_REQUEST_ID, REQUEST_ID);
        try {
            publisher.publish(TOPIC, message(KEY, 1));
        } finally {
            MDC.remove(RequestIdFilter.MDC_REQUEST_ID);
        }

        assertThat(messaging.messages(TOPIC)).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo(KEY);
            assertThat(message.producer()).isEqualTo(SERVICE);
            assertThat(message.correlationId()).isEqualTo(REQUEST_ID);
        });
    }

    @Test
    void keepsTheOrderOfEachKey() {
        IntStream.range(0, MESSAGES).forEach(number -> publisher.publish(TOPIC, message("key-" + number % KEYS, number)));

        List<PublishedMessage> messages = messaging.messages(TOPIC);
        assertThat(messages).hasSize(MESSAGES);
        IntStream.range(0, KEYS).forEach(key -> assertThat(messages)
                .filteredOn(message -> message.key().equals("key-" + key))
                .extracting(message -> message.payload().get(NUMBER).asInt())
                .containsExactlyElementsOf(
                        IntStream.range(0, MESSAGES).filter(number -> number % KEYS == key).boxed().toList()));
    }

    @Test
    void refusesToPublishInsideATransaction() {
        TransactionTemplate transaction = new TransactionTemplate(new NoOpTransactionManager());

        assertThatIllegalStateException().isThrownBy(() -> transaction.executeWithoutResult(
                status -> publisher.publish(TOPIC, message(KEY, 1))));
        assertThat(messaging.messages(TOPIC)).isEmpty();
    }

    @Test
    void publishesTheLargestAcceptedMessage() {
        publisher.publish(TOPIC, Message.of(
                EVENT, KEY, Map.of("text", "x".repeat(EnvelopeSerializer.MAX_MESSAGE_BYTES - ENVELOPE_BYTES))
        ));

        assertThat(messaging.messages(TOPIC)).hasSize(1);
    }

    @Test
    void refusesATopicThatDoesNotExist() {
        assertThatExceptionOfType(ServiceUnavailableException.class)
                .isThrownBy(() -> availability.requireAvailable(MISSING_TOPIC));
        assertThatExceptionOfType(ServiceUnavailableException.class).isThrownBy(
                () -> publisher.publish(MISSING_TOPIC, Message.of(MISSING_TOPIC_EVENT, KEY, Map.of(NUMBER, 1))));
    }

    private static Message message(String key, int number) {
        return Message.of(EVENT, key, Map.of(NUMBER, number));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        TopicDeclaration topic() {
            return TopicDeclaration.of(TOPIC);
        }
    }

    private static final class NoOpTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
