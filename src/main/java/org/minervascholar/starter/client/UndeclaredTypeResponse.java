package org.minervascholar.starter.client;

import java.io.IOException;
import java.io.InputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpResponse;

// O Spring lê o Content-Type antes de tratar o status, e um valor inválido viraria um erro de argumento do usuário.
record UndeclaredTypeResponse(ClientHttpResponse response, HttpHeaders headers) implements ClientHttpResponse {

    static ClientHttpResponse replaceInvalidContentType(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        ClientHttpResponse response = execution.execute(request, body);
        try {
            response.getHeaders().getContentType();
            return response;
        } catch (InvalidMediaTypeException exception) {
            HttpHeaders headers = new HttpHeaders();
            headers.putAll(response.getHeaders());
            headers.remove(HttpHeaders.CONTENT_TYPE);
            return new UndeclaredTypeResponse(response, headers);
        }
    }

    @Override
    public HttpHeaders getHeaders() {
        return headers;
    }

    @Override
    public HttpStatusCode getStatusCode() throws IOException {
        return response.getStatusCode();
    }

    @Override
    public String getStatusText() throws IOException {
        return response.getStatusText();
    }

    @Override
    public InputStream getBody() throws IOException {
        return response.getBody();
    }

    @Override
    public void close() {
        response.close();
    }
}
