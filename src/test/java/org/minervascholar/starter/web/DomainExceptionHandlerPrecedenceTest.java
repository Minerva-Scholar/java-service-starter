package org.minervascholar.starter.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.ConnectException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@WebMvcTest(DomainExceptionHandlerPrecedenceTest.DomainController.class)
@Import({
        DomainExceptionHandlerPrecedenceTest.DomainController.class,
        DomainExceptionHandlerPrecedenceTest.DomainExceptionHandler.class
})
class DomainExceptionHandlerPrecedenceTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void domainHandlerTakesPrecedenceOverDefaultHandler() throws Exception {
        mockMvc.perform(get("/domain/conflict"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Domain Conflict"))
                .andExpect(jsonPath("$.detail").value("Duplicate enrollment."));
    }

    @Test
    void domainHandlerKeepsItsResponseWhenTheCauseIsAnUnavailableDependency() throws Exception {
        mockMvc.perform(get("/domain/dependency"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Domain Conflict"));
    }

    @Test
    void unhandledExceptionStillFallsBackToDefaultHandler() throws Exception {
        mockMvc.perform(get("/domain/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.detail").value("An unexpected internal error occurred."));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    static class DomainConflictException extends RuntimeException {
        DomainConflictException(String message) {
            super(message);
        }

        DomainConflictException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    @RestControllerAdvice
    static class DomainExceptionHandler {

        @ExceptionHandler(DomainConflictException.class)
        ProblemDetail handleConflict(DomainConflictException exception) {
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.CONFLICT,
                    exception.getMessage()
            );
            problem.setTitle("Domain Conflict");
            return problem;
        }
    }

    @RestController
    @RequestMapping("/domain")
    static class DomainController {

        @GetMapping("/conflict")
        void conflict() {
            throw new DomainConflictException("Duplicate enrollment.");
        }

        @GetMapping("/dependency")
        void dependency() {
            throw new DomainConflictException(
                    "Provider failure.",
                    new DataAccessResourceFailureException("Database unavailable.", new ConnectException())
            );
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("internal-failure");
        }
    }
}
