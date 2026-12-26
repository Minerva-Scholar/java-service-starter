package org.minervascholar.starter.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

class RestClientFactoryAutoConfigurationTest {

    private static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration SERVICE_CONNECT_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration SERVICE_READ_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration CLIENT_CONNECT_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration CLIENT_READ_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration FORWARD_CONNECT_TIMEOUT = Duration.ofSeconds(6);
    private static final Duration FORWARD_READ_TIMEOUT = Duration.ofSeconds(30);

    private static final Consumer<RestClient.Builder> NO_CUSTOMIZATION = builder -> {
    };

    private static final List<Class<?>> SPRING_CLIENT_TYPES = List.of(
            RestClient.Builder.class,
            RestClientCustomizer.class,
            ClientHttpRequestFactory.class,
            ClientHttpRequestFactoryBuilder.class,
            HttpClientSettings.class);

    private final ApplicationContextRunner springRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    HttpClientAutoConfiguration.class,
                    ImperativeHttpClientAutoConfiguration.class,
                    RestClientAutoConfiguration.class));

    private final ApplicationContextRunner contextRunner = springRunner
            .withConfiguration(AutoConfigurations.of(RestClientFactoryAutoConfiguration.class));

    @Test
    void appliesDefaultTimeouts() {
        contextRunner.run(context -> {
            HttpClientProperties properties = context.getBean(HttpClientProperties.class);

            assertThat(properties).isEqualTo(new HttpClientProperties(DEFAULT_CONNECT_TIMEOUT, DEFAULT_READ_TIMEOUT));
        });
    }

    @Test
    void appliesServiceTimeoutsOverTheTimeoutsOfTheSpringBuilder() {
        withRecordedSettings()
                .withPropertyValues(
                        "minerva.http-client.connect-timeout=" + SERVICE_CONNECT_TIMEOUT.toMillis(),
                        "minerva.http-client.read-timeout=" + SERVICE_READ_TIMEOUT.toMillis(),
                        "spring.http.clients.connect-timeout=" + FORWARD_CONNECT_TIMEOUT.toMillis(),
                        "spring.http.clients.read-timeout=" + FORWARD_READ_TIMEOUT.toMillis())
                .run(context -> {
                    context.getBean(RestClientFactory.class).internal(NO_CUSTOMIZATION);

                    assertTimeouts(lastSettings(context.getBean(ClientHttpRequestFactoryBuilder.class)),
                            SERVICE_CONNECT_TIMEOUT, SERVICE_READ_TIMEOUT);
                });
    }

    @Test
    void appliesTimeoutsOfASingleClient() {
        withRecordedSettings().run(context -> {
            context.getBean(RestClientFactory.class).internal(CLIENT_CONNECT_TIMEOUT, CLIENT_READ_TIMEOUT, NO_CUSTOMIZATION);
            assertTimeouts(lastSettings(context.getBean(ClientHttpRequestFactoryBuilder.class)),
                    CLIENT_CONNECT_TIMEOUT, CLIENT_READ_TIMEOUT);

            context.getBean(RestClientFactory.class).external(CLIENT_READ_TIMEOUT, CLIENT_CONNECT_TIMEOUT, NO_CUSTOMIZATION);
            assertTimeouts(lastSettings(context.getBean(ClientHttpRequestFactoryBuilder.class)),
                    CLIENT_READ_TIMEOUT, CLIENT_CONNECT_TIMEOUT);
        });
    }

    @Test
    void addsNoBeanThatConfiguresTheSpringBuilder() {
        springRunner.run(springContext -> contextRunner.run(context -> {
            assertThat(context).hasSingleBean(RestClientFactory.class);
            for (Class<?> type : SPRING_CLIENT_TYPES) {
                assertThat(context.getBeanNamesForType(type)).isEqualTo(springContext.getBeanNamesForType(type));
            }
        }));
    }

    @Test
    void keepsBaseAndSpringTimeoutsIndependent() {
        withRecordedSettings()
                .withPropertyValues(
                        "spring.http.clients.connect-timeout=" + FORWARD_CONNECT_TIMEOUT.toMillis(),
                        "spring.http.clients.read-timeout=" + FORWARD_READ_TIMEOUT.toMillis())
                .run(context -> {
                    context.getBean(RestClientFactory.class).internal(NO_CUSTOMIZATION);

                    assertTimeouts(lastSettings(context.getBean(ClientHttpRequestFactoryBuilder.class)),
                            DEFAULT_CONNECT_TIMEOUT, DEFAULT_READ_TIMEOUT);
                    assertTimeouts(context.getBean(HttpClientSettings.class),
                            FORWARD_CONNECT_TIMEOUT, FORWARD_READ_TIMEOUT);
                });
    }

    @Test
    void skipsFactoryWithoutRestClientSupport() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RestClientFactoryAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("org.springframework.boot.restclient"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(RestClientFactory.class);
                });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ApplicationContextRunner withRecordedSettings() {
        ClientHttpRequestFactoryBuilder recorder = mock(ClientHttpRequestFactoryBuilder.class);
        when(recorder.build(any(HttpClientSettings.class))).thenReturn(mock(ClientHttpRequestFactory.class));
        return contextRunner.withBean(ClientHttpRequestFactoryBuilder.class, () -> recorder);
    }

    private static HttpClientSettings lastSettings(ClientHttpRequestFactoryBuilder<?> recorder) {
        ArgumentCaptor<HttpClientSettings> settings = ArgumentCaptor.forClass(HttpClientSettings.class);
        verify(recorder, atLeastOnce()).build(settings.capture());
        return settings.getValue();
    }

    private static void assertTimeouts(HttpClientSettings settings, Duration connectTimeout, Duration readTimeout) {
        assertThat(settings.connectTimeout()).isEqualTo(connectTimeout);
        assertThat(settings.readTimeout()).isEqualTo(readTimeout);
    }
}
