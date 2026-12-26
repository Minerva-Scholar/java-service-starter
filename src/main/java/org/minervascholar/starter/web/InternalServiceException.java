package org.minervascholar.starter.web;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

public class InternalServiceException extends RestClientResponseException {

    private static final String ERRORS_PROPERTY = "errors";
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    public InternalServiceException(
            String message,
            HttpStatusCode status,
            String statusText,
            HttpHeaders headers,
            byte[] body
    ) {
        super(message, status, statusText, headers, body, StandardCharsets.UTF_8);
    }

    public Optional<ProblemDetail> problem() {
        if (!getStatusCode().isError() || !hasProblemContentType()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(JSON_MAPPER.readValue(getResponseBodyAsByteArray(), ProblemBody.class))
                    .map(this::toProblemDetail);
        } catch (JacksonException exception) {
            return Optional.empty();
        }
    }

    private boolean hasProblemContentType() {
        MediaType contentType = getResponseHeaders().getContentType();
        return contentType != null && contentType.isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    // O instance do serviço chamado fica de fora: o Spring preenche o da rota que o usuário chamou.
    private ProblemDetail toProblemDetail(ProblemBody body) {
        ProblemDetail problem = ProblemDetail.forStatus(getStatusCode());
        if (body.type() != null) {
            problem.setType(body.type());
        }
        problem.setTitle(body.title());
        problem.setDetail(body.detail());
        if (body.errors() != null) {
            problem.setProperty(ERRORS_PROPERTY, body.errors());
        }
        return problem;
    }

    private record ProblemBody(URI type, String title, String detail, Object errors) {
    }
}
