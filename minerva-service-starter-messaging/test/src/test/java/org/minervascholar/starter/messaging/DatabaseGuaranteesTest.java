package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.testing.AbstractPostgresMessagingIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@TestPropertySource(properties = {
        "spring.application.name=spaces",
        "spring.flyway.locations=classpath:db/effect",
        "spring.flyway.default-schema=" + DatabaseGuaranteesTest.SCHEMA,
        "spring.datasource.hikari.schema=" + DatabaseGuaranteesTest.SCHEMA,
        "minerva.messaging.consumer.concurrency=3",
        "minerva.messaging.processed-messages.enabled=true",
        "minerva.messaging.outbox.enabled=true"
})
class DatabaseGuaranteesTest extends AbstractPostgresMessagingIntegrationTest {

    static final String SCHEMA = "consumption";

    private static final MessageTopic EVENTS = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic RESULTS = MessageTopic.events("spaces.room.v1");
    private static final MessageTopic ABSENT = MessageTopic.commands("notification.email.v1");
    private static final String EVENT = "people.affiliation.changed";
    private static final String RESULT = "spaces.room.changed";
    private static final String COMMAND = "notification.email.send";
    private static final String KEY = "7";
    private static final String LAST_KEY = "8";
    private static final int REPETITIONS = 12;

    @Autowired
    private OutboxPublisher outbox;

    @Autowired
    private MessagePublisher publisher;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private AtomicInteger failuresLeft;

    @BeforeEach
    void resetFailures() {
        failuresLeft.set(0);
        jdbcTemplate.update("DELETE FROM tb_efeito");
    }

    @Test
    void recordsTheEffectOnceWhenTheSameMessageIsHandledInParallel() {
        Message message = Message.of(EVENT, KEY, Map.of());

        IntStream.range(0, REPETITIONS).forEach(index -> messaging.publish(EVENTS, message.withKey(KEY + index)));

        messaging.awaitMessages(RESULTS, 1);
        IntStream.range(0, REPETITIONS).forEach(index ->
                messaging.publish(EVENTS, Message.of(EVENT, KEY + index, Map.of())));
        messaging.awaitMessages(RESULTS, REPETITIONS + 1);
        assertThat(messaging.messages(RESULTS)).hasSize(REPETITIONS + 1);
        assertThat(effects(message.eventId())).isEqualTo(1);
        assertThat(messaging.deadLetters(EVENTS)).isEmpty();
    }

    @Test
    void handlesAgainAMessageThatFailed() {
        failuresLeft.set(1);
        Message message = Message.of(EVENT, KEY, Map.of());

        messaging.publish(EVENTS, message);

        messaging.awaitMessages(RESULTS, 1);
        assertThat(messaging.messages(RESULTS)).hasSize(1);
        assertThat(effects(message.eventId())).isEqualTo(1);
        assertThat(failuresLeft).hasValue(0);
    }

    @Test
    void showsAtOnceEverythingThatTheOutboxPublishes() {
        transactions.executeWithoutResult(transaction -> IntStream.rangeClosed(1, 3).forEach(number ->
                outbox.publish(RESULTS, Message.of(RESULT, KEY, Map.of("number", number)))));

        assertThat(messaging.messages(RESULTS)).extracting(message -> message.payload().path("number").asInt())
                .containsExactly(1, 2, 3);
    }

    @Test
    void publishesInATopicCreatedLaterWithoutHoldingTheOthers() {
        transactions.executeWithoutResult(transaction -> {
            outbox.publish(ABSENT, Message.of(COMMAND, KEY, Map.of()));
            outbox.publish(RESULTS, Message.of(RESULT, KEY, Map.of()));
        });
        assertThat(messaging.awaitMessages(RESULTS, 1)).hasSize(1);

        messaging.createTopic(ABSENT);

        assertThat(messaging.awaitMessages(ABSENT, 1)).hasSize(1);
    }

    @Test
    void refusesToPublishDirectlyInsideATransaction() {
        assertThatIllegalStateException().isThrownBy(() -> transactions.executeWithoutResult(transaction ->
                publisher.publish(RESULTS, Message.of(RESULT, LAST_KEY, Map.of()))));

        assertThat(messaging.messages(RESULTS)).isEmpty();
    }

    private int effects(UUID eventId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM tb_efeito WHERE id_evento = ?", Integer.class, eventId);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        @Bean
        AtomicInteger failuresLeft() {
            return new AtomicInteger();
        }

        @Bean
        MessageConsumer affiliations(JdbcTemplate jdbcTemplate, OutboxPublisher outbox, AtomicInteger failuresLeft) {
            return MessageConsumer.of(EVENTS).on(EVENT, Map.class, message -> {
                jdbcTemplate.update("INSERT INTO tb_efeito (id_evento) VALUES (?)", message.eventId());
                outbox.publish(RESULTS, Message.of(RESULT, message.key(), Map.of()));
                if (failuresLeft.getAndUpdate(left -> Math.max(left - 1, 0)) > 0) {
                    throw new IllegalStateException("temporary");
                }
            }).retry(Duration.ofMillis(50));
        }

        @Bean
        TopicDeclaration results() {
            return TopicDeclaration.of(RESULTS);
        }
    }
}
