package org.minervascholar.starter.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

// Precedência acima do ProblemDetailsExceptionHandler padrão do Spring Boot, mas abaixo de handlers de domínio com HIGHEST_PRECEDENCE.
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
@RestControllerAdvice
public class DefaultProblemExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(DefaultProblemExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException exception) {
        ProblemDetail problem = ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "validation-error",
                "Validation Error",
                "Request validation failed."
        );

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        problem.setProperty("errors", fieldErrors);
        return problem;
    }

    @ExceptionHandler(DomainException.class)
    public ProblemDetail handleDomain(DomainException exception) {
        return ProblemDetails.of(
                exception.status(),
                exception.type(),
                exception.title(),
                exception.getMessage()
        );
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ProblemDetail handleServiceUnavailable(ServiceUnavailableException exception) {
        return DependencyProblems.serviceUnavailable(exception);
    }

    @ExceptionHandler(RestClientException.class)
    public ProblemDetail handleOutboundCall(RestClientException exception) {
        return switch (OutboundCallFailure.of(exception)) {
            case NOT_CONNECTED -> DependencyProblems.serviceUnavailable(exception);
            case READ_TIMEOUT -> DependencyProblems.gatewayTimeout(exception);
            case INVALID_RESPONSE -> DependencyProblems.badGateway(exception);
            case OTHER -> handleUnexpected(exception);
        };
    }

    @ExceptionHandler(InternalServiceException.class)
    public ProblemDetail handleInternalService(InternalServiceException exception) {
        return exception.problem()
                .map(problem -> DependencyProblems.propagated(exception, problem))
                .orElseGet(() -> DependencyProblems.badGateway(exception));
    }

    @ExceptionHandler(BadGatewayException.class)
    public ProblemDetail handleBadGateway(BadGatewayException exception) {
        return DependencyProblems.badGateway(exception);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ProblemDetail handleUnauthorized(UnauthorizedException exception) {
        return ProblemDetails.of(
                HttpStatus.UNAUTHORIZED,
                "unauthorized",
                "Unauthorized",
                exception.getMessage()
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNoResourceFound(NoResourceFoundException exception) {
        return ProblemDetails.of(
                HttpStatus.NOT_FOUND,
                "not-found",
                "Not Found",
                "Resource not found: " + exception.getResourcePath()
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethodNotSupported(HttpRequestMethodNotSupportedException exception) {
        return ProblemDetails.of(
                HttpStatus.METHOD_NOT_ALLOWED,
                "method-not-allowed",
                "Method Not Allowed",
                exception.getMessage()
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ProblemDetail handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException exception) {
        return ProblemDetails.of(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "unsupported-media-type",
                "Unsupported Media Type",
                exception.getMessage()
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        return ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "bad-request",
                "Bad Request",
                "Invalid value for parameter '" + exception.getName() + "'."
        );
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ProblemDetail handleMissingParameter(MissingServletRequestParameterException exception) {
        return ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "bad-request",
                "Bad Request",
                "Missing required parameter '" + exception.getParameterName() + "'."
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleMessageNotReadable(HttpMessageNotReadableException exception) {
        return ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "bad-request",
                "Bad Request",
                "Malformed request body."
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException exception) {
        return ProblemDetails.of(
                HttpStatus.BAD_REQUEST,
                "invalid-argument",
                "Invalid Argument",
                exception.getMessage()
        );
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception exception) {
        log.error("Unhandled exception during request processing", RedactedThrowable.forLog(exception));
        return ProblemDetails.of(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "internal-error",
                "Internal Server Error",
                "An unexpected internal error occurred."
        );
    }
}
