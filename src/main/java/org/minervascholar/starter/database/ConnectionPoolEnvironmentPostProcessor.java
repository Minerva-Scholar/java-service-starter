package org.minervascholar.starter.database;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

public class ConnectionPoolEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String CONNECTION_TIMEOUT_PROPERTY = "spring.datasource.hikari.connection-timeout";
    public static final Duration DEFAULT_CONNECTION_TIMEOUT = Duration.ofSeconds(5);
    public static final String VALIDATION_TIMEOUT_PROPERTY = "spring.datasource.hikari.validation-timeout";
    public static final Duration DEFAULT_VALIDATION_TIMEOUT = Duration.ofSeconds(1);

    private static final String PROPERTY_SOURCE_NAME = "minervaConnectionPoolDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addLast(new MapPropertySource(
                PROPERTY_SOURCE_NAME,
                Map.of(
                        CONNECTION_TIMEOUT_PROPERTY, DEFAULT_CONNECTION_TIMEOUT.toMillis(),
                        VALIDATION_TIMEOUT_PROPERTY, DEFAULT_VALIDATION_TIMEOUT.toMillis()
                )
        ));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
