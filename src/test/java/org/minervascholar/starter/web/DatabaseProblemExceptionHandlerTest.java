package org.minervascholar.starter.web;

import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.NestedTransactionNotSupportedException;
import org.springframework.transaction.TransactionSuspensionNotSupportedException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(DatabaseProblemExceptionHandlerTest.FailingController.class)
@Import(DatabaseProblemExceptionHandlerTest.FailingController.class)
class DatabaseProblemExceptionHandlerTest {

    private static final String DOMAIN_ENDPOINT = "/failure/domain";
    private static final String UNAUTHORIZED_ENDPOINT = "/failure/unauthorized";
    private static final String UNAVAILABLE_ENDPOINT = "/failure/unavailable";
    private static final String NESTED_ENDPOINT = "/failure/nested";
    private static final String SUSPENSION_ENDPOINT = "/failure/suspension";
    private static final String READ_TIMEOUT_ENDPOINT = "/failure/read-timeout";
    private static final String REFUSED_AFTER_TIMEOUT_ENDPOINT = "/failure/refused-after-timeout";
    private static final String CAUSE_PARAM = "cause";

    private static final String TYPE_ITEM_NOT_FOUND = "item-not-found";
    private static final String TYPE_UNAUTHORIZED = "unauthorized";
    private static final String TYPE_SERVICE_UNAVAILABLE = "service-unavailable";
    private static final String TYPE_GATEWAY_TIMEOUT = "gateway-timeout";
    private static final String TYPE_INTERNAL_ERROR = "internal-error";
    private static final String MESSAGE = "failure";

    @Autowired
    private MockMvc mockMvc;

    @ParameterizedTest
    @EnumSource(DatabaseCause.class)
    void keepsStatusOfDomainExceptionCausedByDatabase(DatabaseCause cause) throws Exception {
        mockMvc.perform(get(DOMAIN_ENDPOINT).param(CAUSE_PARAM, cause.name()))
                .andExpect(problem(HttpStatus.NOT_FOUND, TYPE_ITEM_NOT_FOUND));
    }

    @ParameterizedTest
    @EnumSource(DatabaseCause.class)
    void keepsStatusOfUnauthorizedExceptionCausedByDatabase(DatabaseCause cause) throws Exception {
        mockMvc.perform(get(UNAUTHORIZED_ENDPOINT).param(CAUSE_PARAM, cause.name()))
                .andExpect(problem(HttpStatus.UNAUTHORIZED, TYPE_UNAUTHORIZED));
    }

    @ParameterizedTest
    @EnumSource(DatabaseCause.class)
    void keepsStatusOfServiceUnavailableExceptionCausedByDatabase(DatabaseCause cause) throws Exception {
        mockMvc.perform(get(UNAVAILABLE_ENDPOINT).param(CAUSE_PARAM, cause.name()))
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE));
    }

    @Test
    void respondsGatewayTimeoutOnReadTimeoutWithoutTheHookOfTheStarter() throws Exception {
        mockMvc.perform(get(READ_TIMEOUT_ENDPOINT))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT));
    }

    @Test
    void respondsServiceUnavailableWhenConnectionIsRefusedAfterTreatedReadTimeout() throws Exception {
        mockMvc.perform(get(REFUSED_AFTER_TIMEOUT_ENDPOINT))
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE));
    }

    @Test
    void keepsInternalErrorOnUnsupportedTransaction() throws Exception {
        mockMvc.perform(get(NESTED_ENDPOINT))
                .andExpect(problem(HttpStatus.INTERNAL_SERVER_ERROR, TYPE_INTERNAL_ERROR));
        mockMvc.perform(get(SUSPENSION_ENDPOINT))
                .andExpect(problem(HttpStatus.INTERNAL_SERVER_ERROR, TYPE_INTERNAL_ERROR));
    }

    enum DatabaseCause {

        RESOURCE_FAILURE(() -> new DataAccessResourceFailureException(MESSAGE)),
        TRANSACTION_NOT_CREATED(() -> new CannotCreateTransactionException(MESSAGE)),
        TRANSACTION_SYSTEM(() -> new TransactionSystemException(MESSAGE)),
        UNCATEGORIZED(() -> new UncategorizedSQLException(MESSAGE, null, new SQLException(MESSAGE)));

        private final Supplier<RuntimeException> exception;

        DatabaseCause(Supplier<RuntimeException> exception) {
            this.exception = exception;
        }
    }

    static class ItemNotFoundException extends DomainException {

        ItemNotFoundException(Throwable cause) {
            super(HttpStatus.NOT_FOUND, TYPE_ITEM_NOT_FOUND, "Item Not Found", "Item not found.");
            initCause(cause);
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    @RestController
    static class FailingController {

        @GetMapping(DOMAIN_ENDPOINT)
        void domain(@RequestParam(CAUSE_PARAM) DatabaseCause cause) {
            throw new ItemNotFoundException(cause.exception.get());
        }

        @GetMapping(UNAUTHORIZED_ENDPOINT)
        void unauthorized(@RequestParam(CAUSE_PARAM) DatabaseCause cause) {
            throw new UnauthorizedException(MESSAGE, cause.exception.get());
        }

        @GetMapping(UNAVAILABLE_ENDPOINT)
        void unavailable(@RequestParam(CAUSE_PARAM) DatabaseCause cause) {
            throw new ServiceUnavailableException(cause.exception.get());
        }

        @GetMapping(READ_TIMEOUT_ENDPOINT)
        void readTimeout() {
            throw new DataAccessResourceFailureException(MESSAGE,
                    new SQLException(MESSAGE, "08006", new SocketTimeoutException(MESSAGE)));
        }

        @GetMapping(REFUSED_AFTER_TIMEOUT_ENDPOINT)
        void refusedAfterTimeout() {
            DatabaseReadTimeoutRecord.updateCurrentRequest(true);
            throw new DataAccessResourceFailureException(MESSAGE,
                    new SQLException(MESSAGE, "08001", new ConnectException(MESSAGE)));
        }

        @GetMapping(NESTED_ENDPOINT)
        void nested() {
            throw new NestedTransactionNotSupportedException(MESSAGE);
        }

        @GetMapping(SUSPENSION_ENDPOINT)
        void suspension() {
            throw new TransactionSuspensionNotSupportedException(MESSAGE);
        }
    }
}
