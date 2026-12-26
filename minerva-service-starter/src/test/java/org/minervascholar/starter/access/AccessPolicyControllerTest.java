package org.minervascholar.starter.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.openapi.OpenApiEnvironmentPostProcessor;
import org.minervascholar.starter.web.PublicEndpoint;
import org.minervascholar.starter.web.RequireScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

class AccessPolicyControllerTest {

    private static final String SERVICE = "demo";
    private static final String SERVICE_NAME_PROPERTY = "spring.application.name=" + SERVICE;
    private static final String WITHOUT_DATA_SOURCE =
            "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration";
    private static final String DOCS_DISABLED = OpenApiEnvironmentPostProcessor.API_DOCS_ENABLED_PROPERTY + "=false";
    private static final String POLICY_PATH = "/demo/internal/access-policy";
    private static final String ITEMS_PATH = "/demo/v1/items";
    private static final String LOGIN_PATH = "/demo/v1/login";
    private static final String HEALTH_PATH = "/demo/health";
    private static final String DOCS_PATH = "/demo/docs/**";
    private static final String SCOPE_READ = "demo:read";
    private static final String GET = "GET";
    private static final String POST = "POST";

    @Nested
    @SpringBootTest(classes = TestApplication.class, properties = {SERVICE_NAME_PROPERTY, WITHOUT_DATA_SOURCE})
    @AutoConfigureMockMvc
    @ActiveProfiles(OpenApiEnvironmentPostProcessor.DEV_PROFILE)
    class WithDevProfile {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private AccessPolicyProvider accessPolicyProvider;

        @Test
        void servesPolicyWithServiceEndpointsAndPublicDocs() throws Exception {
            mockMvc.perform(get(POLICY_PATH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.service").value(SERVICE))
                    .andExpect(jsonPath("$.endpoints", hasSize(4)))
                    .andExpect(jsonPath("$.endpoints[0].method").value(GET))
                    .andExpect(jsonPath("$.endpoints[0].path").value(DOCS_PATH))
                    .andExpect(jsonPath("$.endpoints[0].access").value(AccessRule.PUBLIC.name()))
                    .andExpect(jsonPath("$.endpoints[0].scopes", empty()))
                    .andExpect(jsonPath("$.endpoints[1].path").value(HEALTH_PATH))
                    .andExpect(jsonPath("$.endpoints[1].access").value(AccessRule.PUBLIC.name()))
                    .andExpect(jsonPath("$.endpoints[2].path").value(ITEMS_PATH))
                    .andExpect(jsonPath("$.endpoints[2].access").value(AccessRule.SCOPES.name()))
                    .andExpect(jsonPath("$.endpoints[2].scopes", contains(SCOPE_READ)))
                    .andExpect(jsonPath("$.endpoints[3].method").value(POST))
                    .andExpect(jsonPath("$.endpoints[3].path").value(LOGIN_PATH))
                    .andExpect(jsonPath("$.endpoints[3].access").value(AccessRule.PUBLIC.name()));
        }

        @Test
        void exposesOwnPolicyAsBean() {
            assertThat(accessPolicyProvider.policy().service()).isEqualTo(SERVICE);
            assertThat(accessPolicyProvider.policy().endpoints())
                    .extracting(AccessPolicyEndpoint::path)
                    .containsExactly(DOCS_PATH, HEALTH_PATH, ITEMS_PATH, LOGIN_PATH);
        }
    }

    @Nested
    @SpringBootTest(classes = TestApplication.class, properties = {SERVICE_NAME_PROPERTY, WITHOUT_DATA_SOURCE})
    @AutoConfigureMockMvc
    class WithoutDevProfile {

        @Autowired
        private AccessPolicyProvider accessPolicyProvider;

        @Test
        void leavesDocsOutOfPolicy() {
            assertThat(accessPolicyProvider.policy().endpoints())
                    .extracting(AccessPolicyEndpoint::path)
                    .containsExactly(HEALTH_PATH, ITEMS_PATH, LOGIN_PATH);
        }
    }

    @Nested
    @SpringBootTest(classes = TestApplication.class, properties = {SERVICE_NAME_PROPERTY, WITHOUT_DATA_SOURCE, DOCS_DISABLED})
    @AutoConfigureMockMvc
    @ActiveProfiles(OpenApiEnvironmentPostProcessor.DEV_PROFILE)
    class WithDevProfileAndDocsDisabled {

        @Autowired
        private AccessPolicyProvider accessPolicyProvider;

        @Test
        void leavesDocsOutOfPolicy() {
            assertThat(accessPolicyProvider.policy().endpoints())
                    .extracting(AccessPolicyEndpoint::path)
                    .doesNotContain(DOCS_PATH);
        }
    }

    @Test
    void failsStartupWhenEndpointIsPublicAndScoped() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(WebMvcAutoConfiguration.class, AccessPolicyAutoConfiguration.class))
                .withPropertyValues(SERVICE_NAME_PROPERTY)
                .withBean(ContradictoryController.class)
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("@PublicEndpoint"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(DemoController.class)
    static class TestApplication {
    }

    @RestController
    static class DemoController {

        @GetMapping(ITEMS_PATH)
        @RequireScope(SCOPE_READ)
        String items() {
            return "items";
        }

        @PostMapping(LOGIN_PATH)
        @PublicEndpoint
        String login() {
            return "token";
        }

        @GetMapping(HEALTH_PATH)
        String health() {
            return "up";
        }
    }

    @RestController
    static class ContradictoryController {

        @GetMapping(ITEMS_PATH)
        @PublicEndpoint
        @RequireScope(SCOPE_READ)
        String items() {
            return "items";
        }
    }
}
