package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.minervascholar.starter.messaging.processed.ProcessedMessageEntity;
import org.springframework.boot.LazyInitializationBeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

class MessagingTablesTest {

    private static final String PROCESSED_TABLE = "tb_mensagem_processada";
    private static final String PROCESSED_HISTORY = "flyway_schema_history_mensagem_processada";
    private static final String OUTBOX_TABLE = "tb_outbox";
    private static final String OUTBOX_HISTORY = "flyway_schema_history_outbox";
    private static final String[] SERVICE_TABLES = {"tb_conta", "flyway_schema_history"};

    private final String schema = MessagingDatabase.newSchema();
    private final ApplicationContextRunner service =
            MessagingDatabase.service(schema, (topic, key, body) -> { });

    @Test
    void createsNothingByDefault() {
        service.run(context -> {
            assertThat(tables(context)).containsExactlyInAnyOrder(SERVICE_TABLES);
            assertThat(context).doesNotHaveBean(OutboxPublisher.class).doesNotHaveBean(ProcessedMessages.class)
                    .doesNotHaveBean(RepeatingTask.class);
        });
    }

    @Test
    void addsEachTableToAServiceThatAlreadyHasItsOwn() {
        service.run(context -> assertThat(context).hasNotFailed());

        service.withPropertyValues(MessagingDatabase.PROCESSED_MESSAGES).run(context -> assertThat(tables(context))
                .contains(SERVICE_TABLES).contains(PROCESSED_TABLE, PROCESSED_HISTORY).hasSize(4));
        service.withPropertyValues(MessagingDatabase.PROCESSED_MESSAGES, MessagingDatabase.OUTBOX)
                .run(context -> assertThat(tables(context))
                        .contains(SERVICE_TABLES)
                        .contains(PROCESSED_TABLE, PROCESSED_HISTORY, OUTBOX_TABLE, OUTBOX_HISTORY)
                        .hasSize(6));
        service.withPropertyValues(MessagingDatabase.PROCESSED_MESSAGES, MessagingDatabase.OUTBOX)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void createsTheTablesBeforeJpaChecksTheSchema() {
        service.withPropertyValues(MessagingDatabase.PROCESSED_MESSAGES)
                .withUserConfiguration(ProcessedMessageEntity.Scan.class)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @CsvSource({
            MessagingDatabase.PROCESSED_MESSAGES + ", false", MessagingDatabase.PROCESSED_MESSAGES + ", true",
            MessagingDatabase.OUTBOX + ", false", MessagingDatabase.OUTBOX + ", true"
    })
    void doesNotStartWithoutADatabase(String table, boolean lazy) {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ValidationAutoConfiguration.class,
                        MessagingAutoConfiguration.class,
                        MessagingTablesAutoConfiguration.class
                ))
                .withBean(MessageTransport.class, () -> (topic, key, body) -> { })
                .withPropertyValues("spring.application.name=people", table)
                .withInitializer(context -> {
                    if (lazy) {
                        context.addBeanFactoryPostProcessor(new LazyInitializationBeanFactoryPostProcessor());
                    }
                })
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("need the database of the service"));
    }

    @Test
    void doesNotStartWithTheMigrationsOfTheServiceTurnedOff() {
        service.run(context -> assertThat(context).hasNotFailed());

        service.withPropertyValues("spring.flyway.enabled=false", MessagingDatabase.OUTBOX)
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining("Flyway"));
    }

    private List<String> tables(ApplicationContext context) {
        return context.getBean(JdbcTemplate.class).queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = ?", String.class, schema
        );
    }
}
