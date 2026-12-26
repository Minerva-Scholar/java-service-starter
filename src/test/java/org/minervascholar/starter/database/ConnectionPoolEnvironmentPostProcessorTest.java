package org.minervascholar.starter.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.SQLExceptionOverride;
import java.time.Duration;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.web.ReadTimeoutRecorder;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.DefaultResourceLoader;

class ConnectionPoolEnvironmentPostProcessorTest {

    private static final String DATASOURCE_URL_ARGUMENT = "--spring.datasource.url=jdbc:postgresql://localhost/minerva";
    private static final Duration SERVICE_CONNECTION_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration SERVICE_VALIDATION_TIMEOUT = Duration.ofMillis(500);
    private static final Duration SERVICE_SOCKET_TIMEOUT = Duration.ofSeconds(60);
    private static final String SOCKET_TIMEOUT_DRIVER_PROPERTY = "socketTimeout";

    @Test
    void limitsPoolWaitValidationAndQueryByDefault() {
        assertThat(poolTimeouts()).isEqualTo(new PoolTimeouts(
                ConnectionPoolEnvironmentPostProcessor.DEFAULT_CONNECTION_TIMEOUT,
                ConnectionPoolEnvironmentPostProcessor.DEFAULT_VALIDATION_TIMEOUT,
                ConnectionPoolEnvironmentPostProcessor.DEFAULT_SOCKET_TIMEOUT));
    }

    @Test
    void keepsTimeoutsDefinedByTheService() {
        assertThat(poolTimeouts(
                argument(ConnectionPoolEnvironmentPostProcessor.CONNECTION_TIMEOUT_PROPERTY, SERVICE_CONNECTION_TIMEOUT),
                argument(ConnectionPoolEnvironmentPostProcessor.VALIDATION_TIMEOUT_PROPERTY, SERVICE_VALIDATION_TIMEOUT),
                "--" + ConnectionPoolEnvironmentPostProcessor.SOCKET_TIMEOUT_PROPERTY
                        + "=" + SERVICE_SOCKET_TIMEOUT.toSeconds()
        )).isEqualTo(new PoolTimeouts(
                SERVICE_CONNECTION_TIMEOUT, SERVICE_VALIDATION_TIMEOUT, SERVICE_SOCKET_TIMEOUT));
    }

    @Test
    void keepsExceptionOverrideDefinedByTheService() {
        String serviceArgument = "--" + ConnectionPoolEnvironmentPostProcessor.EXCEPTION_OVERRIDE_PROPERTY
                + "=" + ServiceExceptionOverride.class.getName();

        assertThat(exceptionOverride()).isEqualTo(ReadTimeoutRecorder.class.getName());
        assertThat(exceptionOverride(serviceArgument)).isEqualTo(ServiceExceptionOverride.class.getName());
    }

    @Test
    void skipsExceptionOverrideWithoutHikari() {
        StandardEnvironment environment = new StandardEnvironment();
        SpringApplication application = new SpringApplication(DataSourceConfiguration.class);
        application.setResourceLoader(new DefaultResourceLoader(new FilteredClassLoader("com.zaxxer.hikari")));

        new ConnectionPoolEnvironmentPostProcessor().postProcessEnvironment(environment, application);

        assertThat(environment.containsProperty(ConnectionPoolEnvironmentPostProcessor.EXCEPTION_OVERRIDE_PROPERTY))
                .isFalse();
    }

    private static String argument(String property, Duration value) {
        return "--" + property + "=" + value.toMillis();
    }

    private static PoolTimeouts poolTimeouts(String... serviceArguments) {
        return withDataSource(dataSource -> new PoolTimeouts(
                Duration.ofMillis(dataSource.getConnectionTimeout()),
                Duration.ofMillis(dataSource.getValidationTimeout()),
                Duration.ofSeconds(Long.parseLong(
                        dataSource.getDataSourceProperties().getProperty(SOCKET_TIMEOUT_DRIVER_PROPERTY)))
        ), serviceArguments);
    }

    private static String exceptionOverride(String... serviceArguments) {
        return withDataSource(HikariDataSource::getExceptionOverrideClassName, serviceArguments);
    }

    private static <T> T withDataSource(Function<HikariDataSource, T> reader, String... serviceArguments) {
        SpringApplication application = new SpringApplication(DataSourceConfiguration.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        String[] arguments = new String[serviceArguments.length + 1];
        arguments[0] = DATASOURCE_URL_ARGUMENT;
        System.arraycopy(serviceArguments, 0, arguments, 1, serviceArguments.length);
        try (ConfigurableApplicationContext context = application.run(arguments)) {
            return reader.apply(context.getBean(HikariDataSource.class));
        }
    }

    public static class ServiceExceptionOverride implements SQLExceptionOverride {
    }

    private record PoolTimeouts(Duration connection, Duration validation, Duration socket) {
    }

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(DataSourceAutoConfiguration.class)
    static class DataSourceConfiguration {
    }
}
