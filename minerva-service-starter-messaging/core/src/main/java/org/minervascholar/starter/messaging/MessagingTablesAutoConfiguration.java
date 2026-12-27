package org.minervascholar.starter.messaging;

import java.util.EnumSet;
import java.util.Set;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.minervascholar.starter.messaging.MessagingTables.Table;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.AnyNestedCondition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.NoneNestedConditions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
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
