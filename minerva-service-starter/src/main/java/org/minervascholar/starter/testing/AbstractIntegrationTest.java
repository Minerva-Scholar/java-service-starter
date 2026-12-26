package org.minervascholar.starter.testing;

import java.util.List;
import java.util.UUID;
import org.minervascholar.starter.web.RequestContextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {
    protected static final String HEADER_USER_ID = RequestContextExtractor.HEADER_USER_ID;
    protected static final String HEADER_USER_EMAIL = RequestContextExtractor.HEADER_USER_EMAIL;
    protected static final String HEADER_ACCOUNT_TYPE = RequestContextExtractor.HEADER_ACCOUNT_TYPE;
    protected static final String HEADER_USER_PROFILES = RequestContextExtractor.HEADER_USER_PROFILES;
    protected static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    protected static final String TEST_USER_EMAIL = "user@minerva.test";
    protected static final String TEST_ACCOUNT_TYPE = "STUDENT";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    protected HttpHeaders gatewayHeaders(
            String userId,
            String email,
            String accountType,
            List<String> profiles
    ) {
        HttpHeaders headers = new HttpHeaders();
        addIfPresent(headers, HEADER_USER_ID, userId);
        addIfPresent(headers, HEADER_USER_EMAIL, email);
        addIfPresent(headers, HEADER_ACCOUNT_TYPE, accountType);
        if (profiles != null) {
            headers.add(HEADER_USER_PROFILES, String.join(" ", profiles));
        }
        return headers;
    }

    protected HttpHeaders authenticatedHeaders() {
        return authenticatedHeaders(TEST_USER_ID, TEST_USER_EMAIL);
    }

    protected HttpHeaders authenticatedHeaders(UUID userId) {
        return authenticatedHeaders(userId, TEST_USER_EMAIL);
    }

    protected HttpHeaders authenticatedHeaders(UUID userId, String email) {
        return authenticatedHeaders(userId, email, TEST_ACCOUNT_TYPE);
    }

    protected HttpHeaders authenticatedHeaders(UUID userId, String email, String accountType) {
        return gatewayHeaders(userId.toString(), email, accountType, List.of());
    }

    protected HttpHeaders profileHeaders(String... profiles) {
        return gatewayHeaders(null, null, null, List.of(profiles));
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
