package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.testing.AbstractPostgresIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = {
        "spring.application.name=database",
        "spring.datasource.hikari.minimum-idle=" + DatabaseUnresponsiveProblemTest.IDLE_CONNECTIONS
})
@AutoConfigureMockMvc
class DatabaseUnresponsiveProblemTest {

    static final int IDLE_CONNECTIONS = 3;

    private static final String QUERY_ENDPOINT = "/unresponsive/query";
    private static final String TYPE_SERVICE_UNAVAILABLE = "service-unavailable";
    private static final String SELECT_ONE_SQL = "SELECT 1";
    private static final Duration RESPONSE_LIMIT = Duration.ofSeconds(10);
    private static final long POOL_FILL_POLL_MILLIS = 50;
    // O Hikari só valida a conexão parada há mais de 500 ms.
    private static final long IDLE_BEFORE_VALIDATION_MILLIS = 600;

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(AbstractPostgresIntegrationTest.POSTGRES_IMAGE);

    static {
        POSTGRES.start();
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private HikariDataSource dataSource;

    @DynamicPropertySource
    static void registerPostgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void respondsServiceUnavailableWellBeforeTheGatewayTimeout() throws Exception {
        fillPool();
        DockerClientFactory.instance().client().pauseContainerCmd(POSTGRES.getContainerId()).exec();
        try {
            Instant start = Instant.now();

            mockMvc.perform(get(QUERY_ENDPOINT))
                    .andExpect(problem(HttpStatus.SERVICE_UNAVAILABLE, TYPE_SERVICE_UNAVAILABLE));

            assertThat(Duration.between(start, Instant.now())).isLessThan(RESPONSE_LIMIT);
        } finally {
            DockerClientFactory.instance().client().unpauseContainerCmd(POSTGRES.getContainerId()).exec();
        }
    }

    private void fillPool() throws Exception {
        dataSource.getConnection().close();
        while (dataSource.getHikariPoolMXBean().getIdleConnections() < IDLE_CONNECTIONS) {
            Thread.sleep(POOL_FILL_POLL_MILLIS);
        }
        Thread.sleep(IDLE_BEFORE_VALIDATION_MILLIS);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(QueryController.class)
    static class TestApplication {
    }

    @RestController
    static class QueryController {

        private final JdbcTemplate jdbcTemplate;

        QueryController(JdbcTemplate jdbcTemplate) {
            this.jdbcTemplate = jdbcTemplate;
        }

        @GetMapping(QUERY_ENDPOINT)
        void query() {
            jdbcTemplate.execute(SELECT_ONE_SQL);
        }
    }
}
