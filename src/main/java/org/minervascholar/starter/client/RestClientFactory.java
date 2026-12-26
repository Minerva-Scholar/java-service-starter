package org.minervascholar.starter.client;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.minervascholar.starter.web.RequestContextExtractor;
import org.minervascholar.starter.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.http.client.HttpRedirects;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class RestClientFactory {

    private static final List<String> IDENTITY_HEADERS = List.of(
            RequestContextExtractor.HEADER_USER_ID,
            RequestContextExtractor.HEADER_USER_EMAIL,
            RequestContextExtractor.HEADER_ACCOUNT_TYPE,
            RequestContextExtractor.HEADER_USER_PROFILES
    );

    private final Supplier<RestClient.Builder> springBuilder;
    private final ClientHttpRequestFactoryBuilder<?> requestFactoryBuilder;
    private final HttpClientSettings settings;

    public RestClientFactory(
            Supplier<RestClient.Builder> springBuilder,
            ClientHttpRequestFactoryBuilder<?> requestFactoryBuilder,
            HttpClientSettings settings
    ) {
        this.springBuilder = springBuilder;
        this.requestFactoryBuilder = requestFactoryBuilder;
        this.settings = settings.withRedirects(HttpRedirects.DONT_FOLLOW);
    }

    public RestClient internal(Consumer<RestClient.Builder> customizer) {
        return internal(settings, customizer);
    }

    public RestClient internal(
            Duration connectTimeout,
            Duration readTimeout,
            Consumer<RestClient.Builder> customizer
    ) {
        return internal(settings.withTimeouts(connectTimeout, readTimeout), customizer);
    }

    public RestClient external(Consumer<RestClient.Builder> customizer) {
        return external(settings, customizer);
    }

    public RestClient external(
            Duration connectTimeout,
            Duration readTimeout,
            Consumer<RestClient.Builder> customizer
    ) {
        return external(settings.withTimeouts(connectTimeout, readTimeout), customizer);
    }

    private RestClient internal(HttpClientSettings clientSettings, Consumer<RestClient.Builder> customizer) {
        return customized(clientSettings, customizer)
                .requestInterceptor(RestClientFactory::forwardRequestContext)
                .defaultStatusHandler(RestClientFactory::isUnsuccessful, ResponseFailures::throwInternal)
                .build();
    }

    private RestClient external(HttpClientSettings clientSettings, Consumer<RestClient.Builder> customizer) {
        return customized(clientSettings, customizer)
                .defaultStatusHandler(RestClientFactory::isUnsuccessful, ResponseFailures::throwExternal)
                .build();
    }

    // O Spring usa o primeiro tratamento de status que casa: o do serviço é registrado antes do da fábrica.
    private RestClient.Builder customized(HttpClientSettings clientSettings, Consumer<RestClient.Builder> customizer) {
        RestClient.Builder builder = springBuilder.get()
                .clone()
                .requestFactory(requestFactoryBuilder.build(clientSettings));
        customizer.accept(builder);
        return builder.requestInterceptor(UndeclaredTypeResponse::replaceInvalidContentType);
    }

    private static ClientHttpResponse forwardRequestContext(
            HttpRequest outbound,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        String requestId = MDC.get(RequestIdFilter.MDC_REQUEST_ID);
        if (requestId != null) {
            outbound.getHeaders().set(RequestContextExtractor.HEADER_REQUEST_ID, requestId);
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            IDENTITY_HEADERS.forEach(name -> forwardHeader(attributes.getRequest(), outbound, name));
        }
        return execution.execute(outbound, body);
    }

    // Um cabeçalho vazio segue vazio: para o serviço chamado, a ausência significa falta de autenticação.
    private static void forwardHeader(HttpServletRequest inbound, HttpRequest outbound, String name) {
        List<String> values = Collections.list(inbound.getHeaders(name));
        if (!values.isEmpty()) {
            outbound.getHeaders().put(name, values);
        }
    }

    private static boolean isUnsuccessful(HttpStatusCode status) {
        return status.isError() || status.is3xxRedirection() && !HttpStatus.NOT_MODIFIED.isSameCodeAs(status);
    }
}
