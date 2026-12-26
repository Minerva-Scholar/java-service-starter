package org.minervascholar.starter.database;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.datasource.DelegatingDataSource;

@AutoConfiguration(before = FlywayAutoConfiguration.class)
@ConditionalOnClass({FlywayConfigurationCustomizer.class, DelegatingDataSource.class})
public class MigrationAutoConfiguration {

    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    FlywayConfigurationCustomizer migrationsWithoutSocketTimeout() {
        return configuration -> {
            if (configuration.getDataSource() != null) {
                configuration.dataSource(new MigrationDataSource(configuration.getDataSource()));
            }
        };
    }
}
