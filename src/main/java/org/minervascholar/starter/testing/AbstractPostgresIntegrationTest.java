package org.minervascholar.starter.testing;

import java.util.List;
import org.minervascholar.starter.web.RequestContextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractPostgresIntegrationTest {

    public static final String POSTGRES_IMAGE = "postgres:17-alpine";

    protected static final String HEADER_USER_ID = RequestContextExtractor.HEADER_USER_ID;
    protected static final String HEADER_USER_EMAIL = RequestContextExtractor.HEADER_USER_EMAIL;
    protected static final String HEADER_TENANT_ID = RequestContextExtractor.HEADER_TENANT_ID;
    protected static final String HEADER_ACCOUNT_TYPE = RequestContextExtractor.HEADER_ACCOUNT_TYPE;
    protected static final String HEADER_USER_PROFILES = RequestContextExtractor.HEADER_USER_PROFILES;

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(POSTGRES_IMAGE);

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void registerPostgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    protected HttpHeaders gatewayHeaders(
            String userId,
            String email,
            String tenantId,
            String accountType,
            List<String> profiles
    ) {
        HttpHeaders headers = new HttpHeaders();
        addIfPresent(headers, HEADER_USER_ID, userId);
        addIfPresent(headers, HEADER_USER_EMAIL, email);
        addIfPresent(headers, HEADER_TENANT_ID, tenantId);
        addIfPresent(headers, HEADER_ACCOUNT_TYPE, accountType);
        if (profiles != null) {
            headers.add(HEADER_USER_PROFILES, String.join(" ", profiles));
        }
        return headers;
    }

    protected HttpHeaders profileHeaders(String... profiles) {
        return gatewayHeaders(null, null, null, null, List.of(profiles));
    }

    protected String toJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private static void addIfPresent(HttpHeaders headers, String name, String value) {
        if (value != null) {
            headers.add(name, value);
        }
    }
}
