package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.account.Account;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

class OutboxTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final MessageTopic PROTECTED = MessageTopic.commands("notification.email.v1").protectedContent();
    private static final String KEY = "7";
    private static final String CONTENT = "temporary-password";

    private final ApplicationContextRunner service =
            MessagingDatabase.service(MessagingDatabase.newSchema(), (topic, key, body) -> { })
                    .withPropertyValues(MessagingDatabase.OUTBOX);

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

    private static void publish(ApplicationContext context, MessageTopic topic, String key, int number) {
        context.getBean(OutboxPublisher.class).publish(topic, Message.of(eventType(topic), key, Map.of("number", number)));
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
}
