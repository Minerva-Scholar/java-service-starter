package org.minervascholar.starter.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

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

    @ExceptionHandler(UnauthorizedException.class)
    public ProblemDetail handleUnauthorized(UnauthorizedException exception) {
        return ProblemDetails.of(
                HttpStatus.UNAUTHORIZED,
                "unauthorized",
                "Unauthorized",
                exception.getMessage()
        );
    }

    @ExceptionHandler(ForbiddenScopeException.class)
    public ProblemDetail handleForbiddenScope(ForbiddenScopeException exception) {
        return ProblemDetails.of(
                HttpStatus.FORBIDDEN,
                "forbidden",
                "Forbidden",
                exception.getMessage()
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
        log.error("Unhandled exception during request processing", exception);
        return ProblemDetails.of(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "internal-error",
                "Internal Server Error",
                "An unexpected internal error occurred."
        );
    }
}
