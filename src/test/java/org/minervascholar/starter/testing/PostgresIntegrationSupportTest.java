package org.minervascholar.starter.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.web.DomainException;
import org.minervascholar.starter.web.RequestContext;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@TestPropertySource(properties = "spring.application.name=support")
class PostgresIntegrationSupportTest extends AbstractPostgresIntegrationTest {

    private static final String PROFILES_ENDPOINT = "/support/profiles";
    private static final String IDENTITY_ENDPOINT = "/support/identity";
    private static final UUID CUSTOM_USER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String CUSTOM_USER_EMAIL = "ada@minerva.test";
    private static final String CUSTOM_TENANT_ID = "minerva-campus-2";
    private static final String CUSTOM_ACCOUNT_TYPE = "STAFF";
    private static final String ECHO_ENDPOINT = "/support/echo";
    private static final String MISSING_ITEM_ENDPOINT = "/support/items/{id}";
    private static final String PROFILE_STUDENT = "profile:student";
    private static final String PROFILE_MONITOR = "profile:academic:monitor";
    private static final String ECHO_NAME = "Minerva";
    private static final long MISSING_ITEM_ID = 42L;
    private static final String TYPE_ITEM_NOT_FOUND = "item-not-found";
    private static final String TITLE_ITEM_NOT_FOUND = "Item Not Found";
    private static final String SELECT_ONE_SQL = "SELECT 1";

    @Test
    void connectsToSharedPostgresContainer() {
        Integer result = jdbcTemplate.queryForObject(SELECT_ONE_SQL, Integer.class);

        assertThat(result).isEqualTo(1);
    }

    @Test
    void sendsGatewayProfilesHeader() throws Exception {
        mockMvc.perform(get(PROFILES_ENDPOINT).headers(profileHeaders(PROFILE_STUDENT, PROFILE_MONITOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profiles", contains(PROFILE_STUDENT, PROFILE_MONITOR)));
    }

    @Test
    void sendsEmptyProfilesHeaderWhenUserHasNoProfile() throws Exception {
        mockMvc.perform(get(PROFILES_ENDPOINT).headers(profileHeaders()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profiles", empty()));
    }

    @Test
    void sendsDefaultIdentityWithEmptyProfilesAsAuthenticatedGatewayRequest() throws Exception {
        mockMvc.perform(get(IDENTITY_ENDPOINT).headers(authenticatedHeaders()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(TEST_USER_ID.toString()))
                .andExpect(jsonPath("$.email").value(TEST_USER_EMAIL))
                .andExpect(jsonPath("$.tenantId").value(TEST_TENANT_ID))
                .andExpect(jsonPath("$.accountType").value(TEST_ACCOUNT_TYPE))
                .andExpect(jsonPath("$.profiles", empty()));
    }

    @Test
    void sendsGivenTenantAndAccountType() throws Exception {
        mockMvc.perform(get(IDENTITY_ENDPOINT)
                        .headers(authenticatedHeaders(CUSTOM_USER_ID, CUSTOM_USER_EMAIL, CUSTOM_TENANT_ID, CUSTOM_ACCOUNT_TYPE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value(CUSTOM_TENANT_ID))
                .andExpect(jsonPath("$.accountType").value(CUSTOM_ACCOUNT_TYPE));
    }

    @Test
    void omitsTenantAndAccountTypeWhenNullLikeTechnicalAccount() throws Exception {
        mockMvc.perform(get(IDENTITY_ENDPOINT)
                        .headers(authenticatedHeaders(CUSTOM_USER_ID, CUSTOM_USER_EMAIL, null, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(CUSTOM_USER_ID.toString()))
                .andExpect(jsonPath("$.tenantId").doesNotExist())
                .andExpect(jsonPath("$.accountType").doesNotExist());
    }

    @Test
    void sendsGivenUserIdWithDefaultEmail() throws Exception {
        mockMvc.perform(get(IDENTITY_ENDPOINT).headers(authenticatedHeaders(CUSTOM_USER_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(CUSTOM_USER_ID.toString()))
                .andExpect(jsonPath("$.email").value(TEST_USER_EMAIL));
    }

    @Test
    void sendsGivenUserIdAndEmail() throws Exception {
        mockMvc.perform(get(IDENTITY_ENDPOINT).headers(authenticatedHeaders(CUSTOM_USER_ID, CUSTOM_USER_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(CUSTOM_USER_ID.toString()))
                .andExpect(jsonPath("$.email").value(CUSTOM_USER_EMAIL));
    }

    @Test
    void serializesRequestBodyWithToJson() throws Exception {
        mockMvc.perform(post(ECHO_ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(new EchoPayload(ECHO_NAME))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(ECHO_NAME));
    }

    @Test
    void matchesProblemDetailWithTypeAndDetailFragment() throws Exception {
        mockMvc.perform(get(MISSING_ITEM_ENDPOINT, MISSING_ITEM_ID))
                .andExpect(problem(HttpStatus.NOT_FOUND, TYPE_ITEM_NOT_FOUND))
                .andExpect(problem(HttpStatus.NOT_FOUND, TYPE_ITEM_NOT_FOUND, String.valueOf(MISSING_ITEM_ID)));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(SupportController.class)
    static class TestApplication {
    }

    record EchoPayload(String name) {
    }

    record ProfilesResponse(List<String> profiles) {
    }

    record IdentityResponse(UUID userId, String email, List<String> profiles, String tenantId, String accountType) {
    }

    static class ItemNotFoundException extends DomainException {

        ItemNotFoundException(long id) {
            super(HttpStatus.NOT_FOUND, TYPE_ITEM_NOT_FOUND, TITLE_ITEM_NOT_FOUND, "Item not found: " + id);
        }
    }

    @RestController
    static class SupportController {

        @GetMapping(PROFILES_ENDPOINT)
        ProfilesResponse profiles(RequestContext context) {
            return new ProfilesResponse(context.profiles());
        }

        @GetMapping(IDENTITY_ENDPOINT)
        IdentityResponse identity(RequestContext context) {
            return new IdentityResponse(
                    context.requireUserIdAsUuid(),
                    context.userEmail(),
                    context.profiles(),
                    context.tenantId().orElse(null),
                    context.accountType().orElse(null));
        }

        @PostMapping(ECHO_ENDPOINT)
        EchoPayload echo(@RequestBody EchoPayload payload) {
            return payload;
        }

        @GetMapping(MISSING_ITEM_ENDPOINT)
        void missingItem(@PathVariable long id) {
            throw new ItemNotFoundException(id);
        }
    }
}
