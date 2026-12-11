package org.minervascholar.starter.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.minervascholar.starter.testing.ProblemResultMatchers.problem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.minervascholar.starter.web.DomainException;
import org.minervascholar.starter.web.RequestContext;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class PostgresIntegrationSupportTest extends AbstractPostgresIntegrationTest {

    private static final String SCOPES_ENDPOINT = "/support/scopes";
    private static final String ECHO_ENDPOINT = "/support/echo";
    private static final String MISSING_ITEM_ENDPOINT = "/support/items/{id}";
    private static final String SCOPE_READ = "support:read";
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
    void sendsGatewayScopeHeader() throws Exception {
        mockMvc.perform(get(SCOPES_ENDPOINT).headers(scopeHeaders(SCOPE_READ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value(SCOPE_READ));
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

    record ScopeResponse(String scope) {
    }

    static class ItemNotFoundException extends DomainException {

        ItemNotFoundException(long id) {
            super(HttpStatus.NOT_FOUND, TYPE_ITEM_NOT_FOUND, TITLE_ITEM_NOT_FOUND, "Item not found: " + id);
        }
    }

    @RestController
    static class SupportController {

        @GetMapping(SCOPES_ENDPOINT)
        ScopeResponse scopes(RequestContext context) {
            return new ScopeResponse(context.userScope());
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
