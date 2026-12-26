package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.testing.AbstractPostgresIntegrationTest;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@TestPropertySource(properties = {
        "spring.application.name=database",
        "spring.flyway.enabled=false",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.data-source-properties.socketTimeout=2"
})
class DatabaseReadTimeoutProblemTest extends AbstractPostgresIntegrationTest {

    private static final String QUERY_ENDPOINT = "/read-timeout/query";
    private static final String TRANSACTION_ENDPOINT = "/read-timeout/transaction";
    private static final String COMMIT_ENDPOINT = "/read-timeout/commit";
    private static final String LONG_OPERATION_ENDPOINT = "/read-timeout/long-operation";
    private static final String STATEMENT_TIMEOUT_ENDPOINT = "/read-timeout/statement-timeout";
    private static final String QUERY_TIMEOUT_ENDPOINT = "/read-timeout/query-timeout";
    private static final String TRANSACTION_TIMEOUT_ENDPOINT = "/read-timeout/transaction-timeout";
    private static final String LOST_CONNECTION_ENDPOINT = "/read-timeout/lost-connection";
    private static final String LOST_AFTER_TIMEOUT_ENDPOINT = "/read-timeout/lost-after-timeout";
    private static final String LOST_IN_TRANSACTION_AFTER_TIMEOUT_ENDPOINT =
            "/read-timeout/lost-in-transaction-after-timeout";

    private static final String TYPE_SERVICE_UNAVAILABLE = "service-unavailable";
    private static final String TYPE_GATEWAY_TIMEOUT = "gateway-timeout";
    private static final String DETAIL_MAY_HAVE_BEEN_COMPLETED = "may have been completed";
    private static final int SERVICE_LIMIT_SECONDS = 1;
    private static final int LONG_OPERATION_TIMEOUT_MILLIS = 10_000;
    private static final String SELECT_ONE_SQL = "SELECT 1";
    private static final String TERMINATE_CONNECTION_SQL = "SELECT pg_terminate_backend(pg_backend_pid())";
    private static final String SLOW_SQL = "SELECT pg_sleep(4)";
    private static final String CREATE_SLOW_COMMIT_SQL = """
            CREATE TABLE IF NOT EXISTS slow_commit_item (id INT);
            CREATE OR REPLACE FUNCTION slow_commit() RETURNS trigger AS $$
            BEGIN PERFORM pg_sleep(4); RETURN NULL; END $$ LANGUAGE plpgsql;
            DROP TRIGGER IF EXISTS slow_commit ON slow_commit_item;
            CREATE CONSTRAINT TRIGGER slow_commit AFTER INSERT ON slow_commit_item
            DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION slow_commit();
            """;
    private static final String INSERT_WITH_SLOW_COMMIT_SQL = "INSERT INTO slow_commit_item (id) VALUES (1)";

    @BeforeEach
    void createSlowCommit() {
        jdbcTemplate.execute(CREATE_SLOW_COMMIT_SQL);
    }

    @ParameterizedTest
    @ValueSource(strings = {QUERY_ENDPOINT, TRANSACTION_ENDPOINT, COMMIT_ENDPOINT})
    void respondsGatewayTimeoutWhenQueryExceedsTheLimit(String endpoint) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT, DETAIL_MAY_HAVE_BEEN_COMPLETED));
    }

    @ParameterizedTest
    @ValueSource(strings = {STATEMENT_TIMEOUT_ENDPOINT, QUERY_TIMEOUT_ENDPOINT, TRANSACTION_TIMEOUT_ENDPOINT})
    void respondsGatewayTimeoutWhenTheServiceLimitIsExceeded(String endpoint) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT, DETAIL_MAY_HAVE_BEEN_COMPLETED));
    }

    @ParameterizedTest
    @ValueSource(strings = {LOST_AFTER_TIMEOUT_ENDPOINT, LOST_IN_TRANSACTION_AFTER_TIMEOUT_ENDPOINT})
    void respondsServiceUnavailableWhenConnectionIsLostAfterTreatedReadTimeout(String endpoint) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE));
    }

    @Test
    void readTimeoutDoesNotAffectTheNextRequestOnTheSameThread() throws Exception {
        mockMvc.perform(get(COMMIT_ENDPOINT))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT));

        mockMvc.perform(get(LOST_CONNECTION_ENDPOINT))
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE));
    }

    @Test
    void operationWithItsOwnLimitFinishesAndTheNextOneIsLimitedAgain() throws Exception {
        mockMvc.perform(get(LONG_OPERATION_ENDPOINT)).andExpect(status().isOk());

        mockMvc.perform(get(QUERY_ENDPOINT))
                .andExpect(problem(HttpStatus.GATEWAY_TIMEOUT, TYPE_GATEWAY_TIMEOUT));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(SlowController.class)
    static class TestApplication {
    }

    @RestController
    static class SlowController {

        private final JdbcTemplate jdbcTemplate;
        private final TransactionTemplate transactionTemplate;

        SlowController(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
            this.jdbcTemplate = jdbcTemplate;
            this.transactionTemplate = new TransactionTemplate(transactionManager);
        }

        @GetMapping(QUERY_ENDPOINT)
        void query() {
            jdbcTemplate.execute(SLOW_SQL);
        }

        @GetMapping(TRANSACTION_ENDPOINT)
        void transaction() {
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.execute(SLOW_SQL));
        }

        @GetMapping(COMMIT_ENDPOINT)
        void commit() {
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.execute(INSERT_WITH_SLOW_COMMIT_SQL));
        }

        @GetMapping(STATEMENT_TIMEOUT_ENDPOINT)
        void statementTimeout() {
            transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.execute("SET LOCAL statement_timeout = '" + SERVICE_LIMIT_SECONDS + "s'");
                jdbcTemplate.execute(SLOW_SQL);
            });
        }

        @GetMapping(QUERY_TIMEOUT_ENDPOINT)
        void queryTimeout() {
            limitedTransaction().executeWithoutResult(status -> jdbcTemplate.execute(SLOW_SQL));
        }

        @GetMapping(TRANSACTION_TIMEOUT_ENDPOINT)
        void transactionTimeout() {
            limitedTransaction().executeWithoutResult(status -> {
                waitForServiceLimit();
                jdbcTemplate.execute(SELECT_ONE_SQL);
            });
        }

        @GetMapping(LOST_CONNECTION_ENDPOINT)
        void lostConnection() {
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.execute(TERMINATE_CONNECTION_SQL));
        }

        @GetMapping(LOST_AFTER_TIMEOUT_ENDPOINT)
        void lostAfterTimeout() {
            treatReadTimeout();
            jdbcTemplate.execute(TERMINATE_CONNECTION_SQL);
        }

        @GetMapping(LOST_IN_TRANSACTION_AFTER_TIMEOUT_ENDPOINT)
        void lostInTransactionAfterTimeout() {
            treatReadTimeout();
            lostConnection();
        }

        private void treatReadTimeout() {
            assertThatThrownBy(() -> jdbcTemplate.execute(SLOW_SQL)).isInstanceOf(DataAccessException.class);
        }

        private TransactionTemplate limitedTransaction() {
            TransactionTemplate limited = new TransactionTemplate(transactionTemplate.getTransactionManager());
            limited.setTimeout(SERVICE_LIMIT_SECONDS);
            return limited;
        }

        private static void waitForServiceLimit() {
            try {
                Thread.sleep(Duration.ofSeconds(SERVICE_LIMIT_SECONDS).plusMillis(100));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }

        @GetMapping(LONG_OPERATION_ENDPOINT)
        void longOperation() {
            transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.execute((ConnectionCallback<Void>) connection -> {
                    connection.setNetworkTimeout(Runnable::run, LONG_OPERATION_TIMEOUT_MILLIS);
                    return null;
                });
                jdbcTemplate.execute(SLOW_SQL);
            });
        }
    }
}
