package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.testing.AbstractPostgresIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "spring.application.name=database",
        "spring.flyway.enabled=false",
        "spring.datasource.hikari.maximum-pool-size=1",
        "spring.datasource.hikari.connection-timeout=" + DatabaseUnavailableProblemTest.POOL_TIMEOUT_MILLIS
})
class DatabaseUnavailableProblemTest extends AbstractPostgresIntegrationTest {

    static final long POOL_TIMEOUT_MILLIS = 1000;

    private static final String QUERY_ENDPOINT = "/database/query";
    private static final String TRANSACTION_ENDPOINT = "/database/transaction";
    private static final String LOST_CONNECTION_ENDPOINT = "/database/lost-connection";
    private static final String LOST_CONNECTION_IN_TRANSACTION_ENDPOINT = "/database/lost-connection-in-transaction";
    private static final String STOPPED_QUERY_ENDPOINT = "/database/stopped/query";
    private static final String STOPPED_TRANSACTION_ENDPOINT = "/database/stopped/transaction";
    private static final String INVALID_SQL_ENDPOINT = "/database/invalid-sql";
    private static final String DUPLICATE_ENDPOINT = "/database/duplicate";
    private static final String UNCATEGORIZED_ENDPOINT = "/database/uncategorized";
    private static final String PROGRAM_LIMIT_ENDPOINT = "/database/program-limit";

    private static final String TYPE_SERVICE_UNAVAILABLE = "service-unavailable";
    private static final String TYPE_INTERNAL_ERROR = "internal-error";
    private static final String TYPE_CONFLICT = "conflict";
    private static final String DETAIL_TRY_AGAIN_LATER = "Try again later";
    private static final String LOG_DEPENDENCY_UNAVAILABLE = "Dependency unavailable during request processing";

    private static final String LOOPBACK = "127.0.0.1";
    private static final String TABLE = "availability_item";
    private static final String SELECT_ONE_SQL = "SELECT 1";
    private static final String TERMINATE_CONNECTION_SQL = "SELECT pg_terminate_backend(pg_backend_pid())";
    private static final int OVERSIZED_INDEX_ROW_BLOCKS = 2000;
    private static final String UNKNOWN_SQL_STATE = "99999";
    private static final String INSERT_SQL = "INSERT INTO " + TABLE + " (id) VALUES (1)";

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void recreateTable() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS " + TABLE);
        jdbcTemplate.execute("CREATE TABLE " + TABLE + " (id INT PRIMARY KEY, name TEXT)");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            STOPPED_QUERY_ENDPOINT,
            STOPPED_TRANSACTION_ENDPOINT,
            LOST_CONNECTION_ENDPOINT,
            LOST_CONNECTION_IN_TRANSACTION_ENDPOINT
    })
    void respondsServiceUnavailableWhenDatabaseIsUnreachable(String endpoint, CapturedOutput output) throws Exception {
        assertServiceUnavailable(endpoint, output);
    }

    @ParameterizedTest
    @ValueSource(strings = {QUERY_ENDPOINT, TRANSACTION_ENDPOINT})
    void respondsServiceUnavailableWhenPoolIsExhausted(String endpoint, CapturedOutput output) throws Exception {
        try (Connection ignored = dataSource.getConnection()) {
            assertServiceUnavailable(endpoint, output);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {INVALID_SQL_ENDPOINT, UNCATEGORIZED_ENDPOINT, PROGRAM_LIMIT_ENDPOINT})
    void keepsInternalErrorOnSqlFailure(String endpoint) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(problem(HttpStatus.INTERNAL_SERVER_ERROR, TYPE_INTERNAL_ERROR));
    }

    @Test
    void keepsConflictOnDuplicateKey() throws Exception {
        mockMvc.perform(get(DUPLICATE_ENDPOINT))
                .andExpect(problem(HttpStatus.CONFLICT, TYPE_CONFLICT));
    }

    private void assertServiceUnavailable(String endpoint, CapturedOutput output) throws Exception {
        mockMvc.perform(get(endpoint))
                .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE, DETAIL_TRY_AGAIN_LATER))
                .andExpect(content().string(allOf(
                        not(containsString(LOOPBACK)),
                        not(containsString("Hikari")),
                        not(containsString("JDBC")),
                        not(containsString("Exception"))
                )));

        assertThat(output).contains(LOG_DEPENDENCY_UNAVAILABLE).contains("Caused by: ");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(DatabaseController.class)
    static class TestApplication {
    }

    @RestController
    static class DatabaseController {

        private final JdbcTemplate jdbcTemplate;
        private final TransactionTemplate transactionTemplate;

        DatabaseController(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
            this.jdbcTemplate = jdbcTemplate;
            this.transactionTemplate = new TransactionTemplate(transactionManager);
        }

        @GetMapping(QUERY_ENDPOINT)
        void query() {
            jdbcTemplate.execute(SELECT_ONE_SQL);
        }

        @GetMapping(TRANSACTION_ENDPOINT)
        void transaction() {
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.execute(SELECT_ONE_SQL));
        }

        @GetMapping(LOST_CONNECTION_ENDPOINT)
        void lostConnection() {
            jdbcTemplate.execute(TERMINATE_CONNECTION_SQL);
        }

        @GetMapping(LOST_CONNECTION_IN_TRANSACTION_ENDPOINT)
        void lostConnectionInTransaction() {
            transactionTemplate.executeWithoutResult(status -> jdbcTemplate.execute(TERMINATE_CONNECTION_SQL));
        }

        @GetMapping(UNCATEGORIZED_ENDPOINT)
        void uncategorized() {
            throw new UncategorizedSQLException("task", SELECT_ONE_SQL, new SQLException("reason", UNKNOWN_SQL_STATE));
        }

        @GetMapping(STOPPED_QUERY_ENDPOINT)
        void stoppedQuery() throws IOException {
            try (HikariDataSource stopped = stoppedDataSource()) {
                new JdbcTemplate(stopped).execute(SELECT_ONE_SQL);
            }
        }

        @GetMapping(STOPPED_TRANSACTION_ENDPOINT)
        void stoppedTransaction() throws IOException {
            try (HikariDataSource stopped = stoppedDataSource()) {
                new TransactionTemplate(new JdbcTransactionManager(stopped)).executeWithoutResult(status -> { });
            }
        }

        @GetMapping(INVALID_SQL_ENDPOINT)
        void invalidSql() {
            jdbcTemplate.execute("SELECT missing_column FROM " + TABLE);
        }

        @GetMapping(DUPLICATE_ENDPOINT)
        void duplicate() {
            jdbcTemplate.execute(INSERT_SQL);
            jdbcTemplate.execute(INSERT_SQL);
        }

        @GetMapping(PROGRAM_LIMIT_ENDPOINT)
        void programLimit() {
            jdbcTemplate.execute("CREATE INDEX ON " + TABLE + " (name)");
            jdbcTemplate.execute("INSERT INTO " + TABLE + " (id, name) SELECT 1, string_agg(md5(n::text), '') "
                    + "FROM generate_series(1, " + OVERSIZED_INDEX_ROW_BLOCKS + ") n");
        }

        private static HikariDataSource stoppedDataSource() throws IOException {
            HikariDataSource dataSource = new HikariDataSource();
            dataSource.setJdbcUrl("jdbc:postgresql://" + LOOPBACK + ":" + closedPort() + "/minerva");
            dataSource.setConnectionTimeout(POOL_TIMEOUT_MILLIS);
            dataSource.setInitializationFailTimeout(-1);
            return dataSource;
        }

        private static int closedPort() throws IOException {
            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(LOOPBACK))) {
                return socket.getLocalPort();
            }
        }
    }
}
