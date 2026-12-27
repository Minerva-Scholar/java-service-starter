package org.minervascholar.starter.messaging;

import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.minervascholar.starter.messaging.MessagingTables.Table;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.NoneNestedConditions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.transaction.ConfigurableTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

@AutoConfiguration(afterName = {
        "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
        "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration"
})
@Conditional(MessagingTablesAutoConfiguration.AnyTableEnabled.class)
public class MessagingTablesAutoConfiguration {

    private static final String OUTBOX_ENABLED = "minerva.messaging.outbox.enabled";
    private static final String PROCESSED_MESSAGES_ENABLED = "minerva.messaging.processed-messages.enabled";
    private static final String DATA_SOURCE = "javax.sql.DataSource";
    private static final String FLYWAY = "org.flywaydb.core.Flyway";
    private static final String TRANSACTION_MANAGER = "org.springframework.transaction.PlatformTransactionManager";

    private static final Duration CLEANING_INTERVAL = Duration.ofHours(1);
    private static final Duration PROCESSED_MESSAGES_AGE = Duration.ofDays(30);
    private static final Duration SENT_MESSAGES_AGE = Duration.ofDays(1);

    @Configuration(proxyBeanMethods = false)
    @Conditional(DatabaseMissing.class)
    @Lazy(false)
    static class MissingDatabaseConfiguration {

        MissingDatabaseConfiguration() {
            throw new IllegalStateException(OUTBOX_ENABLED + " and " + PROCESSED_MESSAGES_ENABLED
                    + " need the database of the service, with its migrations run by Flyway.");
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnBean(type = {DATA_SOURCE, FLYWAY, TRANSACTION_MANAGER})
    static class TablesConfiguration {

        @Bean
        @ConditionalOnMissingBean
        MessagingTables messagingTables(Flyway serviceMigrations, MessagingProperties properties) {
            Set<Table> tables = EnumSet.noneOf(Table.class);
            if (properties.processedMessages().enabled()) {
                tables.add(Table.PROCESSED_MESSAGES);
            }
            if (properties.outbox().enabled()) {
                tables.add(Table.OUTBOX);
            }
            return new MessagingTables(serviceMigrations, tables);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnBean(type = {DATA_SOURCE, FLYWAY, TRANSACTION_MANAGER})
    @ConditionalOnProperty(PROCESSED_MESSAGES_ENABLED)
    static class ProcessedMessagesConfiguration {

        @Bean
        @ConditionalOnMissingBean(ProcessedMessages.class)
        JdbcProcessedMessages processedMessages(
                DataSource dataSource,
                PlatformTransactionManager transactionManager,
                MessagingTables tables
        ) {
            return new JdbcProcessedMessages(dataSource, transactionManager, tables);
        }

        @Bean
        @ConditionalOnBean(JdbcProcessedMessages.class)
        @ConditionalOnMissingBean(name = "processedMessagesCleaning")
        RepeatingTask processedMessagesCleaning(JdbcProcessedMessages processedMessages) {
            return new RepeatingTask("messaging-processed-messages-cleaning", stopping ->
                    processedMessages.deleteOlderThan(PROCESSED_MESSAGES_AGE) ? Duration.ZERO : CLEANING_INTERVAL);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnBean(type = {DATA_SOURCE, FLYWAY, TRANSACTION_MANAGER})
    @ConditionalOnProperty(OUTBOX_ENABLED)
    static class OutboxConfiguration {

        @Bean
        @ConditionalOnMissingBean
        JdbcOutbox outbox(DataSource dataSource, PlatformTransactionManager transactionManager, MessagingTables tables) {
            return new JdbcOutbox(dataSource, transactionManager, tables);
        }

        @Bean
        @ConditionalOnMissingBean(OutboxPublisher.class)
        JdbcOutboxPublisher outboxPublisher(
                EnvelopeSerializer envelopeSerializer,
                JdbcOutbox outbox,
                DataSource dataSource,
                ObjectProvider<PendingChanges> pendingChanges,
                PlatformTransactionManager transactionManager
        ) {
            JdbcOutboxPublisher publisher = new JdbcOutboxPublisher(
                    envelopeSerializer, outbox, dataSource, pendingChanges.stream().toList()
            );
            if (!(transactionManager instanceof ConfigurableTransactionManager configurable)) {
                throw new IllegalStateException("The outbox needs a transaction manager that accepts listeners, but found "
                        + transactionManager.getClass().getName() + ".");
            }
            configurable.addListener(publisher.transactionListener());
            return publisher;
        }

        @Bean
        @ConditionalOnMissingBean
        OutboxPublication outboxPublication(
                JdbcOutbox outbox, MessageTransport transport, MessagingProperties properties
        ) {
            return new OutboxPublication(outbox, transport, properties.outbox().pollInterval());
        }

        @Bean
        @ConditionalOnMissingBean(name = "outboxPublicationTask")
        RepeatingTask outboxPublicationTask(OutboxPublication publication) {
            return new RepeatingTask("messaging-outbox-publication", publication);
        }

        @Bean
        @ConditionalOnMissingBean(name = "outboxCleaning")
        RepeatingTask outboxCleaning(JdbcOutbox outbox) {
            return new RepeatingTask("messaging-outbox-cleaning", stopping ->
                    outbox.deleteSentBefore(SENT_MESSAGES_AGE) ? Duration.ZERO : CLEANING_INTERVAL);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {
            "jakarta.persistence.EntityManagerFactory", "org.springframework.orm.jpa.EntityManagerHolder"
    })
    @ConditionalOnProperty(OUTBOX_ENABLED)
    static class JpaConfiguration {

        @Bean
        PendingChanges jpaPendingChanges(ObjectProvider<EntityManagerFactory> factories) {
            return new JpaPendingChanges(factories.stream().toList());
        }
    }

    static class AnyTableEnabled extends AnyNestedCondition {

        AnyTableEnabled() {
            super(ConfigurationPhase.PARSE_CONFIGURATION);
        }

        @ConditionalOnProperty(OUTBOX_ENABLED)
        static class Outbox {
        }

        @ConditionalOnProperty(PROCESSED_MESSAGES_ENABLED)
        static class Processed {
        }
    }

    static class DatabaseMissing extends NoneNestedConditions {

        DatabaseMissing() {
            super(ConfigurationPhase.REGISTER_BEAN);
        }

        @ConditionalOnBean(type = {DATA_SOURCE, FLYWAY, TRANSACTION_MANAGER})
        static class Database {
        }
    }
}
