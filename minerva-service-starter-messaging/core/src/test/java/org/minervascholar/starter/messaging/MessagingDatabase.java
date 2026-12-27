package org.minervascholar.starter.messaging;

import java.util.UUID;
import org.minervascholar.starter.database.MigrationAutoConfiguration;
import org.minervascholar.starter.messaging.account.Account;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionManagerCustomizationAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.testcontainers.postgresql.PostgreSQLContainer;

final class MessagingDatabase {

    static final String PROCESSED_MESSAGES = "minerva.messaging.processed-messages.enabled=true";
    static final String OUTBOX = "minerva.messaging.outbox.enabled=true";
    static final String FAST_POLLING = "minerva.messaging.outbox.poll-interval=20ms";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    static {
        POSTGRES.start();
    }

    private MessagingDatabase() {
    }

    static String newSchema() {
        return "service_" + UUID.randomUUID().toString().substring(0, 8);
    }

    static ApplicationContextRunner service(String schema, MessageTransport transport) {
        return serviceWithoutJpa(schema, transport)
                .withConfiguration(AutoConfigurations.of(HibernateJpaAutoConfiguration.class))
                .withUserConfiguration(Entities.class);
    }

    static ApplicationContextRunner serviceWithoutJpa(String schema, MessageTransport transport) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ValidationAutoConfiguration.class,
                        TransactionManagerCustomizationAutoConfiguration.class,
                        TransactionAutoConfiguration.class,
                        DataSourceAutoConfiguration.class,
                        DataSourceTransactionManagerAutoConfiguration.class,
                        JdbcTemplateAutoConfiguration.class,
                        FlywayAutoConfiguration.class,
                        MigrationAutoConfiguration.class,
                        MessagingAutoConfiguration.class,
                        MessagingTablesAutoConfiguration.class
                ))
                .withBean(MessageTransport.class, () -> transport)
                .withPropertyValues(
                        "spring.application.name=people",
                        "spring.datasource.url=" + POSTGRES.getJdbcUrl() + "&currentSchema=" + schema,
                        "spring.datasource.username=" + POSTGRES.getUsername(),
                        "spring.datasource.password=" + POSTGRES.getPassword(),
                        "spring.flyway.default-schema=" + schema,
                        "spring.flyway.locations=classpath:db/service",
                        "spring.jpa.hibernate.ddl-auto=validate"
                );
    }

    @Configuration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = Account.class)
    static class Entities {
    }
}
