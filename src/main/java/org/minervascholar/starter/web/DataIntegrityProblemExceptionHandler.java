package org.minervascholar.starter.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Precisa vir antes do DefaultProblemExceptionHandler, cujo handler de Exception capturaria esta exceção como 500.
@Order(Ordered.HIGHEST_PRECEDENCE + 50)
@RestControllerAdvice
public class DataIntegrityProblemExceptionHandler {

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException exception) {
        return ProblemDetails.of(
                HttpStatus.CONFLICT,
                "conflict",
                "Conflict",
                "The requested operation conflicts with existing data."
        );
    }
}
