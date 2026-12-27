package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.ProcessingResult.Completed;
import org.minervascholar.starter.messaging.ProcessingResult.DeadLetter;
import org.minervascholar.starter.messaging.ProcessingResult.RetryAfter;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class ProcessedMessagesTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String EVENT = "people.affiliation.changed";
    private static final Message MESSAGE = Message.of(EVENT, "7", Map.of());
    private static final byte[] BODY = new EnvelopeSerializer("people", new PayloadProtection(Map.of())).serialize(TOPIC, MESSAGE);
    private static final long LIMIT_SECONDS = 20;
    private static final String INSERT_OLD =
            "INSERT INTO tb_mensagem_processada VALUES (?, now() - make_interval(days => ?))";

    private final RecordingTransport transport = new RecordingTransport();
    private final ApplicationContextRunner service = MessagingDatabase.service(MessagingDatabase.newSchema(), transport)
            .withPropertyValues(
                    MessagingDatabase.PROCESSED_MESSAGES, MessagingDatabase.OUTBOX, MessagingDatabase.FAST_POLLING
            );

    @Test
    void recordsTheEffectOfARepeatedMessageOnce() {
        service.run(context -> {
            assertThat(attempt(context, message -> credit(context))).isInstanceOf(Completed.class);
            assertThat(attempt(context, message -> credit(context))).isInstanceOf(Completed.class);

            assertThat(balance(context)).isEqualTo(1);
        });
    }

    @Test
    void undoesTheRecordOfAMessageThatFailed() {
        service.run(context -> {
            assertThat(attempt(context, message -> {
                credit(context);
                context.getBean(OutboxPublisher.class).publish(TOPIC, MESSAGE);
                throw new IllegalStateException("temporary");
            })).isInstanceOf(RetryAfter.class);
            assertThat(attempt(context, message -> {
                credit(context);
                throw new RejectedMessageException("refused");
            })).isInstanceOf(DeadLetter.class);
            assertThat(balance(context)).isZero();
            assertThat(count(context, "tb_outbox")).isZero();
            assertThat(count(context, "tb_mensagem_processada")).isZero();

            assertThat(attempt(context, message -> credit(context))).isInstanceOf(Completed.class);

            assertThat(balance(context)).isEqualTo(1);
        });
    }

    @Test
    void postponesAMessageThatAnotherInstanceIsHandling() {
        service.run(first -> service.run(second -> {
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch finish = new CountDownLatch(1);
            CompletableFuture<ProcessingResult> handling = CompletableFuture.supplyAsync(() -> attempt(first, message -> {
                credit(first);
                started.countDown();
                finish.await(LIMIT_SECONDS, TimeUnit.SECONDS);
            }));
            assertThat(started.await(LIMIT_SECONDS, TimeUnit.SECONDS)).isTrue();

            assertThat(attempt(second, message -> credit(second))).isInstanceOf(RetryAfter.class);
            finish.countDown();

            assertThat(handling.get(LIMIT_SECONDS, TimeUnit.SECONDS)).isInstanceOf(Completed.class);
            assertThat(attempt(second, message -> credit(second))).isInstanceOf(Completed.class);
            assertThat(balance(second)).isEqualTo(1);
        }));
    }

    @Test
    void deletesOnlyTheOldRecords() {
        service.withPropertyValues("spring.datasource.hikari.auto-commit=false").run(context -> {
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            UUID recent = UUID.randomUUID();
            new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(transaction -> {
                jdbcTemplate.update(INSERT_OLD, UUID.randomUUID(), 31);
                jdbcTemplate.update(INSERT_OLD, recent, 29);
            });

            context.getBean(JdbcProcessedMessages.class).deleteOlderThan(Duration.ofDays(30));

            assertThat(jdbcTemplate.queryForList("SELECT id_evento FROM tb_mensagem_processada", UUID.class))
                    .containsExactly(recent);
        });
    }

    private static ProcessingResult attempt(ApplicationContext context, MessageHandler<Map> handler) {
        MessageConsumer consumer = MessageConsumer.of(TOPIC).on(EVENT, Map.class, handler);
        return context.getBean(MessageProcessor.class).start(consumer, MESSAGE.key(), BODY).attempt();
    }

    private static int count(ApplicationContext context, String table) {
        return context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static void credit(ApplicationContext context) {
        context.getBean(JdbcTemplate.class).update("UPDATE tb_conta SET saldo = saldo + 1 WHERE id_conta = 1");
    }

    private static int balance(ApplicationContext context) {
        return context.getBean(JdbcTemplate.class)
                .queryForObject("SELECT saldo FROM tb_conta WHERE id_conta = 1", Integer.class);
    }
}
