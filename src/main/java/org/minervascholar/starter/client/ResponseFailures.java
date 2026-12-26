package org.minervascholar.starter.client;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.minervascholar.starter.web.InternalServiceException;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

final class ResponseFailures {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private ResponseFailures() {
    }

    static void throwInternal(HttpRequest request, ClientHttpResponse response) throws IOException {
        throw withJsonBody(new InternalServiceException(
                message(request, response.getStatusCode()),
                response.getStatusCode(),
                response.getStatusText(),
                response.getHeaders(),
                response.getBody().readAllBytes()
        ));
    }

    static void throwExternal(HttpRequest request, ClientHttpResponse response) throws IOException {
        HttpStatusCode status = response.getStatusCode();
        String message = message(request, status);
        String statusText = response.getStatusText();
        HttpHeaders headers = response.getHeaders();
        byte[] body = response.getBody().readAllBytes();
        Charset charset = charset(headers.getContentType());
        if (status.is4xxClientError()) {
            throw withJsonBody(HttpClientErrorException.create(message, status, statusText, headers, body, charset));
        }
        if (status.is5xxServerError()) {
            throw withJsonBody(HttpServerErrorException.create(message, status, statusText, headers, body, charset));
        }
        throw withJsonBody(new RestClientResponseException(message, status, statusText, headers, body, charset));
    }

    // A mensagem padrão do Spring traz o corpo da resposta e a query da URL, e o trace registra a mensagem.
    private static String message(HttpRequest request, HttpStatusCode status) {
        return "%d from %s on %s %s".formatted(
                status.value(), request.getURI().getHost(), request.getMethod(), request.getURI().getPath());
    }

    private static RestClientResponseException withJsonBody(RestClientResponseException exception) {
        exception.setBodyConvertFunction(type -> readJson(exception.getResponseBodyAsString(), type));
        return exception;
    }

    private static Object readJson(String body, ResolvableType type) {
        if (body.isBlank()) {
            return null;
        }
        try {
            return JSON_MAPPER.readValue(body, JSON_MAPPER.constructType(type.getType()));
        } catch (JacksonException exception) {
            throw new RestClientException("Could not read the error response as JSON", exception);
        }
    }

    private static Charset charset(MediaType contentType) {
        return contentType == null || contentType.getCharset() == null
                ? StandardCharsets.UTF_8
                : contentType.getCharset();
    }
}
