package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.awaitility.Awaitility.await;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.messaging.account.Account;
import org.minervascholar.starter.web.ServiceUnavailableException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic OTHER_TOPIC = MessageTopic.events("people.person.v1");
    private static final MessageTopic PROTECTED = MessageTopic.commands("notification.email.v1").protectedContent();
    private static final String KEY = "7";
    private static final String OTHER_KEY = "8";
    private static final String CONTENT = "temporary-password";
    private static final Duration LIMIT = Duration.ofSeconds(20);
    private static final Duration OBSERVATION = Duration.ofMillis(500);
    private static final int MESSAGES = 250;
    private static final int THREADS = 6;
    private static final int TRANSACTIONS = 40;

    private final RecordingTransport transport = new RecordingTransport();
    private final ApplicationContextRunner service = MessagingDatabase.service(MessagingDatabase.newSchema(), transport)
            .withPropertyValues(MessagingDatabase.OUTBOX, MessagingDatabase.FAST_POLLING);
    private final ApplicationContextRunner serviceWithoutJpa =
            MessagingDatabase.serviceWithoutJpa(MessagingDatabase.newSchema(), transport)
                    .withPropertyValues(MessagingDatabase.OUTBOX, MessagingDatabase.FAST_POLLING);

    @Test
    void publishesInOrderAfterTheCommit() {
        service.run(context -> {
            inTransaction(context, () -> {
                IntStream.rangeClosed(1, 3).forEach(number -> publish(context, TOPIC, KEY, number));
                pause();
                assertThat(transport.sent).isEmpty();
            });

            awaitNumbers(1, 2, 3);
            await().atMost(LIMIT).until(() -> !context.getBean(JdbcOutbox.class).hasPending(TOPIC));
        });
    }

    @Test
    void discardsTheMessagesOfATransactionThatWasUndone() {
        service.run(context -> {
            assertThatIllegalStateException().isThrownBy(() -> inTransaction(context, () -> {
                publish(context, TOPIC, KEY, 1);
                throw new IllegalStateException("undone");
            }));
            inTransaction(context, () -> publish(context, TOPIC, KEY, 2));

            awaitNumbers(2);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void undoesTheChangeWhenTheTimeEndsBeforeTheMessagesAreStored(boolean withJpa) {
        (withJpa ? service : serviceWithoutJpa).withPropertyValues("spring.datasource.hikari.maximum-pool-size=2").run(context -> {
            TransactionTemplate limited = transactions(context);
            limited.setTimeout(1);

            for (int attempt = 0; attempt < 2; attempt++) {
                assertThatExceptionOfType(QueryTimeoutException.class)
                        .isThrownBy(() -> limited.executeWithoutResult(transaction -> {
                            jdbc(context).update("UPDATE tb_conta SET saldo = 1 WHERE id_conta = 1");
                            publish(context, TOPIC, KEY, 1);
                            pause(Duration.ofMillis(1_100));
                        }));
            }

            assertThat(jdbc(context).queryForObject("SELECT saldo FROM tb_conta WHERE id_conta = 1", Integer.class)).isZero();
            inTransaction(context, () -> publish(context, TOPIC, KEY, 2));
            awaitNumbers(2);
        });
    }

    @Test
    void discardsOnlyTheMessagesOfTheUndoneSavepoint() {
        serviceWithoutJpa.run(context -> {
            TransactionTemplate nested = transactions(context);
            nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);

            inTransaction(context, () -> {
                publish(context, TOPIC, KEY, 1);
                nested.executeWithoutResult(transaction -> {
                    publish(context, TOPIC, KEY, 2);
                    transaction.setRollbackOnly();
                });
                publish(context, TOPIC, KEY, 3);
            });

            awaitNumbers(1, 3);
        });
    }

    @Test
    void separatesTheMessagesOfAnInnerTransaction() {
        service.run(context -> {
            TransactionTemplate inner = transactions(context);
            inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

            transactions(context).executeWithoutResult(outer -> {
                publish(context, TOPIC, KEY, 1);
                inner.executeWithoutResult(transaction -> publish(context, TOPIC, KEY, 2));
                outer.setRollbackOnly();
            });
            inTransaction(context, () -> publish(context, TOPIC, KEY, 3));

            awaitNumbers(2, 3);
        });
    }

    @Test
    void finishesABatchLongerThanTheTimeLimitOfTheService() {
        transport.behavior = message -> pause(Duration.ofMillis(50));
        serviceWithoutJpa.withPropertyValues("spring.transaction.default-timeout=1s").run(context -> {
            Integer[] numbers = IntStream.rangeClosed(1, 40).boxed().toArray(Integer[]::new);
            inTransaction(context, () -> List.of(numbers).forEach(number -> publish(context, TOPIC, KEY, number)));

            awaitNumbers(numbers);
            pause();
            awaitNumbers(numbers);
        });
    }

    @Test
    void waitsForThePublicationInProgressToClear() {
        CountDownLatch publishing = new CountDownLatch(1);
        transport.behavior = message -> {
            publishing.countDown();
            pause(Duration.ofSeconds(3));
        };
        serviceWithoutJpa.withPropertyValues("spring.transaction.default-timeout=1s").run(context -> {
            inTransaction(context, () -> publish(context, TOPIC, KEY, 1));
            assertThat(publishing.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

            context.getBean(OutboxPublication.class).clear();

            assertThat(transport.numbers()).containsExactly(1);
            assertThat(stored(context)).isEmpty();
        });
    }

    @Test
    void doesNotWaitForAFailureThatWasCleared() {
        AtomicInteger failures = new AtomicInteger();
        transport.behavior = message -> {
            if (message.number() == 1) {
                failures.incrementAndGet();
                throw new ServiceUnavailableException(new IllegalStateException("absent"));
            }
        };
        service.run(context -> {
            inTransaction(context, () -> publish(context, TOPIC, KEY, 1));
            await().atMost(LIMIT).until(() -> failures.get() == 3);

            context.getBean(OutboxPublication.class).clear();
            inTransaction(context, () -> publish(context, TOPIC, KEY, 2));

            await().atMost(Duration.ofSeconds(2)).until(() -> transport.numbers().equals(List.of(2)));
        });
    }

    @Test
    void requiresATransactionThatCanStillWrite() {
        service.run(context -> {
            assertThatIllegalStateException().isThrownBy(() -> publish(context, TOPIC, KEY, 1))
                    .withMessageContaining("open transaction");

            TransactionTemplate readOnly = transactions(context);
            readOnly.setReadOnly(true);
            assertThatIllegalStateException()
                    .isThrownBy(() -> readOnly.executeWithoutResult(status -> publish(context, TOPIC, KEY, 1)))
                    .withMessageContaining("read-only");

            assertThatIllegalStateException().isThrownBy(() -> inTransaction(context, () ->
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            publish(context, TOPIC, KEY, 1);
                        }
                    }))).withMessageContaining("would be lost");
            assertThat(stored(context)).isEmpty();
        });
    }

    @Test
    void storesWhatIsPublishedJustBeforeTheCommit() {
        service.run(context -> {
            inTransaction(context, () ->
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void beforeCommit(boolean readOnly) {
                            publish(context, TOPIC, KEY, 1);
                        }
                    }));

            awaitNumbers(1);
        });
    }

    @Test
    void refusesAnInvalidMessageWhenItIsPublished() {
        service.run(context -> inTransaction(context, () -> assertThatExceptionOfType(InvalidMessageException.class)
                .isThrownBy(() -> context.getBean(OutboxPublisher.class).publish(TOPIC, Message.of(
                        eventType(TOPIC), KEY, Map.of("text", "x".repeat(EnvelopeSerializer.MAX_MESSAGE_BYTES)))))));
    }

    @Test
    void storesProtectedContentEncrypted() {
        service.withPropertyValues(
                "minerva.messaging.secret-keys.[notification.email.v1].current=2026-12",
                "minerva.messaging.secret-keys.[notification.email.v1].keys="
                        + "2026-12=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="
        ).run(context -> {
            inTransaction(context, () -> context.getBean(OutboxPublisher.class)
                    .publish(PROTECTED, Message.of(eventType(PROTECTED), KEY, Map.of("text", CONTENT))));

            assertThat(stored(context)).singleElement().asString().contains("ciphertext").doesNotContain(CONTENT);
        });
    }

    @Test
    void givesTheServiceTheErrorOfItsOwnChange() {
        service.run(context -> {
            assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> inTransaction(context, () -> {
                entities(context).find(Account.class, 1L).name = "second";
                publish(context, TOPIC, KEY, 1);
            }));

            assertThat(stored(context)).isEmpty();
        });
    }

    @Test
    void doesNotHoldAKeyWhileItWaitsForARowOfTheService() {
        service.run(context -> {
            CountDownLatch rowLocked = new CountDownLatch(1);
            CompletableFuture<Void> owner = CompletableFuture.runAsync(() -> inTransaction(context, () -> {
                jdbc(context).update("UPDATE tb_conta SET saldo = 10 WHERE id_conta = 1");
                rowLocked.countDown();
                awaitBlockedTransaction(context);
                publish(context, TOPIC, KEY, 1);
            }));
            assertThat(rowLocked.await(LIMIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

            inTransaction(context, () -> {
                Account account = entities(context).find(Account.class, 1L);
                account.balance = 20;
                publish(context, TOPIC, KEY, 2);
            });

            owner.get(LIMIT.toSeconds(), TimeUnit.SECONDS);
            awaitNumbers(1, 2);
        });
    }

    @Test
    void keepsTheOrderOfAKeyBetweenSimultaneousTransactions() {
        service.run(context -> {
            JdbcOutbox outbox = context.getBean(JdbcOutbox.class);
            CompletableFuture<Void>[] second = new CompletableFuture[1];
            inTransaction(context, () -> {
                outbox.add(List.of(outboxMessage(1)));
                second[0] = CompletableFuture.runAsync(() ->
                        inTransaction(context, () -> outbox.add(List.of(outboxMessage(2)))));
                awaitBlockedTransaction(context);
                assertThat(second[0]).isNotDone();
                assertThat(transport.sent).isEmpty();
            });

            second[0].get(LIMIT.toSeconds(), TimeUnit.SECONDS);
            awaitNumbers(1, 2);
        });
    }

    @Test
    void doesNotBlockTransactionsWithTheSameKeysInAnotherOrder() {
        service.run(context -> {
            try (ExecutorService executor = Executors.newFixedThreadPool(THREADS)) {
                List<Future<?>> running = new ArrayList<>();
                for (int index = 0; index < THREADS * TRANSACTIONS; index++) {
                    List<String> keys = new ArrayList<>(List.of("1", "2", "3", "4"));
                    Collections.rotate(keys, index);
                    running.add(executor.submit(() ->
                            inTransaction(context, () -> keys.forEach(key -> publish(context, TOPIC, key, 1)))));
                }
                for (Future<?> transaction : running) {
                    transaction.get(LIMIT.toSeconds(), TimeUnit.SECONDS);
                }
            }

            await().atMost(LIMIT).until(() -> transport.sent.size() == THREADS * TRANSACTIONS * 4);
        });
    }

    @Test
    void publishesFromOneInstanceAtATime() {
        service.run(first -> service.run(second -> {
            transport.behavior = message -> pause(Duration.ofMillis(2));
            inTransaction(first, () ->
                    IntStream.rangeClosed(1, MESSAGES).forEach(number -> publish(first, TOPIC, KEY, number)));

            await().atMost(LIMIT).until(() -> transport.sent.size() >= MESSAGES);
            pause();

            assertThat(transport.numbers()).containsExactlyElementsOf(IntStream.rangeClosed(1, MESSAGES).boxed().toList());
            assertThat(transport.mostSimultaneous).isEqualTo(1);
        }));
    }

    @Test
    void continuesAfterFallingInTheMiddleOfABatch() {
        service.run(context -> {
            AtomicBoolean fallen = new AtomicBoolean();
            transport.behavior = message -> {
                if (message.number() == 3 && fallen.compareAndSet(false, true)) {
                    CompletableFuture.runAsync(() -> jdbc(context).queryForList("""
                            SELECT pg_terminate_backend(pid) FROM pg_stat_activity
                            WHERE state = 'idle in transaction' AND query LIKE '%tb_outbox%'
                            """)).join();
                }
            };

            inTransaction(context, () ->
                    IntStream.rangeClosed(1, 5).forEach(number -> publish(context, TOPIC, KEY, number)));

            awaitNumbers(1, 2, 3, 1, 2, 3, 4, 5);
        });
    }

    @Test
    void doesNotHoldTheOtherTopicsWhenOneFails() {
        AtomicBoolean absent = new AtomicBoolean(true);
        transport.behavior = message -> {
            if (message.topic().equals(TOPIC.name()) && absent.get()) {
                throw new ServiceUnavailableException(new IllegalStateException("absent"));
            }
        };
        service.run(context -> {
            inTransaction(context, () -> {
                publish(context, TOPIC, KEY, 1);
                publish(context, OTHER_TOPIC, KEY, 2);
                publish(context, TOPIC, KEY, 3);
            });

            awaitNumbers(2);
            absent.set(false);
            awaitNumbers(2, 1, 3);
        });
    }

    @Test
    void holdsOnlyTheKeyOfARefusedMessage() {
        AtomicBoolean refusing = new AtomicBoolean(true);
        transport.behavior = message -> {
            if (message.number() == 1 && refusing.get()) {
                throw new InvalidMessageException("refused");
            }
        };
        service.run(context -> {
            inTransaction(context, () -> {
                publish(context, TOPIC, KEY, 1);
                publish(context, TOPIC, KEY, 2);
                publish(context, TOPIC, OTHER_KEY, 3);
            });

            awaitNumbers(3);
            pause();
            assertThat(transport.numbers()).containsExactly(3);
            refusing.set(false);
            awaitNumbers(3, 1, 2);
        });
    }

    @Test
    void deletesOnlyTheMessagesSentLongAgo() {
        transport.behavior = message -> {
            throw new ServiceUnavailableException(new IllegalStateException("down"));
        };
        service.withPropertyValues("spring.datasource.hikari.auto-commit=false").run(context -> {
            inTransaction(context, () ->
                    IntStream.rangeClosed(1, 3).forEach(number -> publish(context, TOPIC, KEY, number)));
            inTransaction(context, () -> {
                jdbc(context).update("UPDATE tb_outbox SET dt_criacao = now() - interval '9 days'");
                jdbc(context).update("UPDATE tb_outbox SET dt_envio = now() - interval '25 hours' WHERE id_outbox = 1");
                jdbc(context).update("UPDATE tb_outbox SET dt_envio = now() - interval '23 hours' WHERE id_outbox = 2");
            });

            context.getBean(JdbcOutbox.class).deleteSentBefore(Duration.ofDays(1));

            assertThat(jdbc(context).queryForList("SELECT id_outbox FROM tb_outbox ORDER BY 1", Long.class))
                    .containsExactly(2L, 3L);
        });
    }

    private static void publish(ApplicationContext context, MessageTopic topic, String key, int number) {
        context.getBean(OutboxPublisher.class).publish(topic, Message.of(eventType(topic), key, Map.of("number", number)));
    }

    private static OutboxMessage outboxMessage(int number) {
        Message message = Message.of(eventType(TOPIC), KEY, Map.of("number", number));
        byte[] body = new EnvelopeSerializer("people", new PayloadProtection(Map.of())).serialize(TOPIC, message);
        return new OutboxMessage(message.eventId(), TOPIC.name(), KEY, body);
    }

    private static String eventType(MessageTopic topic) {
        return topic.name().replace(".v1", ".changed");
    }

    private static void inTransaction(ApplicationContext context, Runnable work) {
        transactions(context).executeWithoutResult(status -> work.run());
    }

    private static TransactionTemplate transactions(ApplicationContext context) {
        return new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    }

    private static EntityManager entities(ApplicationContext context) {
        return SharedEntityManagerCreator.createSharedEntityManager(context.getBean(EntityManagerFactory.class));
    }

    private static JdbcTemplate jdbc(ApplicationContext context) {
        return context.getBean(JdbcTemplate.class);
    }

    private static List<String> stored(ApplicationContext context) {
        return jdbc(context).queryForList("SELECT conteudo FROM tb_outbox", String.class);
    }

    private static void awaitBlockedTransaction(ApplicationContext context) {
        await().atMost(LIMIT).pollInSameThread().until(() -> jdbc(context).queryForObject(
                "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'", Integer.class) > 0);
    }

    private void awaitNumbers(Integer... numbers) {
        await().atMost(LIMIT).untilAsserted(() -> assertThat(transport.numbers()).containsExactly(numbers));
    }

    private static void pause() {
        pause(OBSERVATION);
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
