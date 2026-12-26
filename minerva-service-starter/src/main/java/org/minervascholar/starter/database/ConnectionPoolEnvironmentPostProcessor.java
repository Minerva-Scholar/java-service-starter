package org.minervascholar.starter.database;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.minervascholar.starter.web.ReadTimeoutRecorder;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;

public class ConnectionPoolEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String CONNECTION_TIMEOUT_PROPERTY = "spring.datasource.hikari.connection-timeout";
    public static final Duration DEFAULT_CONNECTION_TIMEOUT = Duration.ofSeconds(5);
    public static final String VALIDATION_TIMEOUT_PROPERTY = "spring.datasource.hikari.validation-timeout";
    public static final Duration DEFAULT_VALIDATION_TIMEOUT = Duration.ofSeconds(1);
    public static final String SOCKET_TIMEOUT_PROPERTY =
            "spring.datasource.hikari.data-source-properties.socketTimeout";
    public static final Duration DEFAULT_SOCKET_TIMEOUT = Duration.ofSeconds(20);

    public static final String EXCEPTION_OVERRIDE_PROPERTY =
            "spring.datasource.hikari.exception-override-class-name";

    private static final String HIKARI_CLASS = "com.zaxxer.hikari.SQLExceptionOverride";
    private static final String PROPERTY_SOURCE_NAME = "minervaConnectionPoolDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> defaults = new HashMap<>();
        defaults.put(CONNECTION_TIMEOUT_PROPERTY, DEFAULT_CONNECTION_TIMEOUT.toMillis());
        defaults.put(VALIDATION_TIMEOUT_PROPERTY, DEFAULT_VALIDATION_TIMEOUT.toMillis());
        defaults.put(SOCKET_TIMEOUT_PROPERTY, DEFAULT_SOCKET_TIMEOUT.toSeconds());
        if (ClassUtils.isPresent(HIKARI_CLASS, application.getClassLoader())) {
            defaults.put(EXCEPTION_OVERRIDE_PROPERTY, ReadTimeoutRecorder.class.getName());
        }
        environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
