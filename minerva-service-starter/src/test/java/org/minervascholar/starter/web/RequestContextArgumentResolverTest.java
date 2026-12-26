package org.minervascholar.starter.web;

import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = RequestContextArgumentResolverTest.SampleController.class)
@Import(RequestContextArgumentResolverTest.SampleController.class)
class RequestContextArgumentResolverTest {

    private static final String ENDPOINT = "/test/me";
    private static final String REQUEST_ID_ENDPOINT = "/test/request-id";
    private static final String REQUEST_ID = "req-789";
    private static final UUID VALID_USER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String INVALID_USER_ID = "not-a-uuid";
    private static final String USER_EMAIL = "ada@minerva.edu";
    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;
    private static final String TYPE_UNAUTHORIZED = "unauthorized";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void injectsRequestContextAndParsesUserUuid() throws Exception {
        mockMvc.perform(get(ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_ID, VALID_USER_ID.toString())
                        .header(RequestContextExtractor.HEADER_USER_EMAIL, USER_EMAIL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId", is(VALID_USER_ID.toString())))
                .andExpect(jsonPath("$.email", is(USER_EMAIL)));
    }

    @Test
    void returnsUnauthorizedProblemWhenUserIdIsMissing() throws Exception {
        mockMvc.perform(get(ENDPOINT))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.type", is(TYPE_UNAUTHORIZED)))
                .andExpect(jsonPath("$.detail", not(emptyOrNullString())));
    }

    @Test
    void returnsUnauthorizedProblemWhenUserIdIsNotUuid() throws Exception {
        mockMvc.perform(get(ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_ID, INVALID_USER_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.type", is(TYPE_UNAUTHORIZED)))
                .andExpect(jsonPath("$.detail", not(emptyOrNullString())));
    }

    @Test
    void resolvesContextWithoutUserHeadersWhenOnlyRequestIdIsRead() throws Exception {
        mockMvc.perform(get(REQUEST_ID_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestId", is(REQUEST_ID)));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    @RestController
    static class SampleController {

        @GetMapping(ENDPOINT)
        Map<String, String> me(RequestContext context) {
            return Map.of(
                    "userId", context.requireUserIdAsUuid().toString(),
                    "email", context.userEmail()
            );
        }

        @GetMapping(REQUEST_ID_ENDPOINT)
        Map<String, String> requestId(RequestContext context) {
            return Map.of("requestId", context.requestId());
        }
    }
}
