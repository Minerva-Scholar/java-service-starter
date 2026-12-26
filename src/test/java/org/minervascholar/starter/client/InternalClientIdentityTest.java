package org.minervascholar.starter.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.web.RequestContext;
import org.minervascholar.starter.web.RequestContextExtractor;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.application.name=identity"
)
class InternalClientIdentityTest {

    private static final String CALLER_ENDPOINT = "/identity/caller";
    private static final String CALLED_ENDPOINT = "/identity/called";
    private static final String USER_ID = "00000000-0000-0000-0000-000000000042";
    private static final String USER_EMAIL = "ada@minerva.test";
    private static final String ACCOUNT_TYPE = "STAFF";
    private static final String REQUEST_ID = "request-42";

    @LocalServerPort
    private int port;

    @ParameterizedTest
    @ValueSource(strings = {"", "profile:student profile:academic:monitor"})
    void calledServiceReceivesTheWholeIdentity(String profiles) {
        Identity identity = RestClient.create("http://localhost:" + port).get()
                .uri(CALLER_ENDPOINT)
                .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID)
                .header(RequestContextExtractor.HEADER_USER_ID, USER_ID)
                .header(RequestContextExtractor.HEADER_USER_EMAIL, USER_EMAIL)
                .header(RequestContextExtractor.HEADER_ACCOUNT_TYPE, ACCOUNT_TYPE)
                .header(RequestContextExtractor.HEADER_USER_PROFILES, profiles)
                .retrieve()
                .body(Identity.class);

        List<String> expectedProfiles = profiles.isEmpty() ? List.of() : List.of(profiles.split(" "));
        assertThat(identity).isEqualTo(new Identity(REQUEST_ID, USER_ID, USER_EMAIL, ACCOUNT_TYPE, expectedProfiles));
    }

    record Identity(String requestId, String userId, String email, String accountType, List<String> profiles) {
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import(IdentityController.class)
    static class TestApplication {
    }

    @RestController
    static class IdentityController {

        private final RestClientFactory restClientFactory;

        IdentityController(RestClientFactory restClientFactory) {
            this.restClientFactory = restClientFactory;
        }

        @GetMapping(CALLER_ENDPOINT)
        Identity caller(@RequestHeader("Host") String host) {
            return restClientFactory.internal(builder -> builder.baseUrl("http://" + host))
                    .get()
                    .uri(CALLED_ENDPOINT)
                    .retrieve()
                    .body(Identity.class);
        }

        @GetMapping(CALLED_ENDPOINT)
        Identity called(RequestContext context, @RequestHeader(RequestContextExtractor.HEADER_REQUEST_ID) String requestId) {
            return new Identity(
                    requestId,
                    context.requireUserIdAsUuid().toString(),
                    context.userEmail(),
                    context.accountType().orElse(null),
                    context.profiles()
            );
        }
    }
}
