package org.minervascholar.starter.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest({
        RequireScopeInterceptorTest.MethodScopedController.class,
        RequireScopeInterceptorTest.ClassScopedController.class
})
@Import({
        RequireScopeInterceptorTest.MethodScopedController.class,
        RequireScopeInterceptorTest.ClassScopedController.class
})
class RequireScopeInterceptorTest {

    private static final String METHOD_BASE_PATH = "/scoped-methods";
    private static final String CLASS_BASE_PATH = "/scoped-class";
    private static final String PUBLIC_PATH = "/public";
    private static final String SINGLE_SCOPE_PATH = "/single";
    private static final String MULTI_SCOPE_PATH = "/multi";
    private static final String CLASS_RESOURCE_PATH = "/resource";

    private static final String PUBLIC_ENDPOINT = METHOD_BASE_PATH + PUBLIC_PATH;
    private static final String SINGLE_SCOPE_ENDPOINT = METHOD_BASE_PATH + SINGLE_SCOPE_PATH;
    private static final String MULTI_SCOPE_ENDPOINT = METHOD_BASE_PATH + MULTI_SCOPE_PATH;
    private static final String CLASS_SCOPED_ENDPOINT = CLASS_BASE_PATH + CLASS_RESOURCE_PATH;

    private static final String SCOPE_READ = "a:read";
    private static final String SCOPE_WRITE = "a:write";
    private static final String SCOPE_ADMIN = "admin:access";
    private static final String SCOPE_OTHER = "other:read";
    private static final String BOTH_SCOPES = SCOPE_READ + " " + SCOPE_WRITE;

    private static final String TYPE_FORBIDDEN = "forbidden";
    private static final String RESPONSE_OK = "ok";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void allowsRequestWithoutRequireScopeAnnotation() throws Exception {
        mockMvc.perform(get(PUBLIC_ENDPOINT))
                .andExpect(status().isOk())
                .andExpect(content().string(RESPONSE_OK));
    }

    @Test
    void allowsMethodScopedRouteWhenScopeIsPresent() throws Exception {
        mockMvc.perform(get(SINGLE_SCOPE_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_SCOPE, SCOPE_READ))
                .andExpect(status().isOk())
                .andExpect(content().string(RESPONSE_OK));
    }

    @Test
    void deniesMethodScopedRouteWhenScopeIsMissing() throws Exception {
        mockMvc.perform(get(SINGLE_SCOPE_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_SCOPE, SCOPE_OTHER))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath("$.type").value(TYPE_FORBIDDEN))
                .andExpect(jsonPath("$.detail", containsString(SCOPE_READ)));
    }

    @Test
    void allowsClassScopedRouteWhenScopeIsPresent() throws Exception {
        mockMvc.perform(get(CLASS_SCOPED_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_SCOPE, SCOPE_ADMIN))
                .andExpect(status().isOk())
                .andExpect(content().string(RESPONSE_OK));
    }

    @Test
    void deniesClassScopedRouteWhenScopeIsMissing() throws Exception {
        mockMvc.perform(get(CLASS_SCOPED_ENDPOINT))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath("$.type").value(TYPE_FORBIDDEN))
                .andExpect(jsonPath("$.detail", containsString(SCOPE_ADMIN)));
    }

    @Test
    void deniesMultiScopeRouteWhenOneScopeIsMissing() throws Exception {
        mockMvc.perform(get(MULTI_SCOPE_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_SCOPE, SCOPE_READ))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath("$.type").value(TYPE_FORBIDDEN))
                .andExpect(jsonPath("$.detail", containsString(SCOPE_WRITE)));
    }

    @Test
    void allowsMultiScopeRouteWhenAllScopesArePresent() throws Exception {
        mockMvc.perform(get(MULTI_SCOPE_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_USER_SCOPE, BOTH_SCOPES))
                .andExpect(status().isOk())
                .andExpect(content().string(RESPONSE_OK));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }

    @RestController
    @RequestMapping(METHOD_BASE_PATH)
    static class MethodScopedController {

        @GetMapping(PUBLIC_PATH)
        String publicEndpoint() {
            return RESPONSE_OK;
        }

        @RequireScope(SCOPE_READ)
        @GetMapping(SINGLE_SCOPE_PATH)
        String singleScopeEndpoint() {
            return RESPONSE_OK;
        }

        @RequireScope({SCOPE_READ, SCOPE_WRITE})
        @GetMapping(MULTI_SCOPE_PATH)
        String multiScopeEndpoint() {
            return RESPONSE_OK;
        }
    }

    @RestController
    @RequireScope(SCOPE_ADMIN)
    @RequestMapping(CLASS_BASE_PATH)
    static class ClassScopedController {

        @GetMapping(CLASS_RESOURCE_PATH)
        String classScopedEndpoint() {
            return RESPONSE_OK;
        }
    }
}
