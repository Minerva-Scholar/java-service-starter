package org.minervascholar.starter.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

class ConnectionPoolEnvironmentPostProcessorTest {

    private static final String DATASOURCE_URL_ARGUMENT = "--spring.datasource.url=jdbc:postgresql://localhost/minerva";
    private static final Duration SERVICE_CONNECTION_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration SERVICE_VALIDATION_TIMEOUT = Duration.ofMillis(500);

    @Test
    void limitsPoolWaitAndValidationByDefault() {
        assertThat(poolTimeouts()).isEqualTo(new PoolTimeouts(
                ConnectionPoolEnvironmentPostProcessor.DEFAULT_CONNECTION_TIMEOUT,
                ConnectionPoolEnvironmentPostProcessor.DEFAULT_VALIDATION_TIMEOUT));
    }

    @Test
    void keepsTimeoutsDefinedByTheService() {
        assertThat(poolTimeouts(
                argument(ConnectionPoolEnvironmentPostProcessor.CONNECTION_TIMEOUT_PROPERTY, SERVICE_CONNECTION_TIMEOUT),
                argument(ConnectionPoolEnvironmentPostProcessor.VALIDATION_TIMEOUT_PROPERTY, SERVICE_VALIDATION_TIMEOUT)
        )).isEqualTo(new PoolTimeouts(SERVICE_CONNECTION_TIMEOUT, SERVICE_VALIDATION_TIMEOUT));
    }

    private static String argument(String property, Duration value) {
        return "--" + property + "=" + value.toMillis();
    }

    private static PoolTimeouts poolTimeouts(String... serviceArguments) {
        SpringApplication application = new SpringApplication(DataSourceConfiguration.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        String[] arguments = new String[serviceArguments.length + 1];
        arguments[0] = DATASOURCE_URL_ARGUMENT;
        System.arraycopy(serviceArguments, 0, arguments, 1, serviceArguments.length);
        try (ConfigurableApplicationContext context = application.run(arguments)) {
            HikariDataSource dataSource = context.getBean(HikariDataSource.class);
            return new PoolTimeouts(
                    Duration.ofMillis(dataSource.getConnectionTimeout()),
                    Duration.ofMillis(dataSource.getValidationTimeout()));
        }
    }

    private record PoolTimeouts(Duration connection, Duration validation) {
    }
    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(DataSourceAutoConfiguration.class)
    static class DataSourceConfiguration {
    }
}
