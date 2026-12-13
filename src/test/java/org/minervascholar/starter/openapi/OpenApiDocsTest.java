package org.minervascholar.starter.openapi;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.web.PageQuery;
import org.minervascholar.starter.web.PublicEndpoint;
import org.minervascholar.starter.web.RequireScope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

class OpenApiDocsTest {

    private static final String SERVICE_NAME_PROPERTY = "spring.application.name=demo";
    private static final String WITHOUT_DATA_SOURCE =
            "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration";
    private static final String OPENAPI_V1 = "/demo/docs/openapi/v1";
    private static final String SWAGGER_UI_INDEX = "/demo/docs/swagger-ui/index.html";
    private static final String ITEMS_PATH = "/demo/v1/items";
    private static final String INTERNAL_PATH = "/demo/v1/internal/items";
    private static final String HEALTH_PATH = "/demo/health";
    private static final String PAGED_PATH = "/demo/v1/pages";
    private static final String PUBLIC_PATH = "/demo/v1/public";
    private static final String SCOPED_PATH = "/demo/v1/scoped";
    private static final String SCOPE_READ = "demo:read";
    private static final String SCOPE_WRITE = "demo:write";
    private static final String API_VERSION = "v1";
    private static final String PAGE_PARAMETER = "page";
    private static final String SIZE_PARAMETER = "size";
    private static final String QUERY = "query";

    @Nested
    @SpringBootTest(classes = TestApplication.class, properties = {SERVICE_NAME_PROPERTY, WITHOUT_DATA_SOURCE})
    @AutoConfigureMockMvc
    @ActiveProfiles(OpenApiEnvironmentPostProcessor.DEV_PROFILE)
    class WithDevProfile {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void publishesVersionedSpecificationWithScopesAndBearerScheme() throws Exception {
            mockMvc.perform(get(OPENAPI_V1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.info.title").value("demo API"))
                    .andExpect(jsonPath("$.servers[0].url").value("/"))
                    .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                    .andExpect(jsonPath("$.paths['" + ITEMS_PATH + "'].get['x-required-scopes']", contains(SCOPE_READ)))
                    .andExpect(jsonPath("$.paths['" + ITEMS_PATH + "'].get.description", containsString(SCOPE_READ)))
                    .andExpect(jsonPath("$.paths['" + INTERNAL_PATH + "']").doesNotExist())
                    .andExpect(jsonPath("$.paths['" + HEALTH_PATH + "']").doesNotExist());
        }

        @Test
        void publishesControllerAndMethodScopesTogether() throws Exception {
            mockMvc.perform(get(OPENAPI_V1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.paths['" + SCOPED_PATH + "'].post['x-required-scopes']",
                            contains(SCOPE_READ, SCOPE_WRITE)));
        }

        @Test
        void publishesPublicEndpointWithoutBearerRequirement() throws Exception {
            mockMvc.perform(get(OPENAPI_V1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.security[0].bearerAuth").exists())
                    .andExpect(jsonPath("$.paths['" + PUBLIC_PATH + "'].get.security", empty()))
                    .andExpect(jsonPath("$.paths['" + PAGED_PATH + "'].get.security").doesNotExist());
        }

        @Test
        void publishesApiVersionAsInfoVersion() throws Exception {
            mockMvc.perform(get(OPENAPI_V1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.info.version").value(API_VERSION));
        }

        @Test
        void publishesPageQueryAsOptionalPageAndSizeQueryParameters() throws Exception {
            String parameters = "$.paths['" + PAGED_PATH + "'].get.parameters";
            String page = parameters + "[?(@.name == 'page')]";
            String size = parameters + "[?(@.name == 'size')]";

            mockMvc.perform(get(OPENAPI_V1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(parameters + "[*].name", containsInAnyOrder(PAGE_PARAMETER, SIZE_PARAMETER)))
                    .andExpect(jsonPath(page + ".in", contains(QUERY)))
                    .andExpect(jsonPath(page + ".required", contains(false)))
                    .andExpect(jsonPath(page + ".schema.minimum", contains(0)))
                    .andExpect(jsonPath(page + ".schema.default", contains(PageQuery.DEFAULT_PAGE)))
                    .andExpect(jsonPath(size + ".in", contains(QUERY)))
                    .andExpect(jsonPath(size + ".required", contains(false)))
                    .andExpect(jsonPath(size + ".schema.minimum", contains(1)))
                    .andExpect(jsonPath(size + ".schema.maximum", contains(PageQuery.MAX_SIZE)))
                    .andExpect(jsonPath(size + ".schema.default", contains(PageQuery.DEFAULT_SIZE)));
        }

        @Test
        void servesSwaggerUi() throws Exception {
            mockMvc.perform(get(SWAGGER_UI_INDEX))
                    .andExpect(status().isOk());
        }
    }

    @Nested
    @SpringBootTest(classes = TestApplication.class, properties = {SERVICE_NAME_PROPERTY, WITHOUT_DATA_SOURCE})
    @AutoConfigureMockMvc
    class WithoutDevProfile {

        @Autowired
        private MockMvc mockMvc;

        @Test
        void doesNotExposeDocs() throws Exception {
            mockMvc.perform(get(OPENAPI_V1)).andExpect(status().isNotFound());
            mockMvc.perform(get(SWAGGER_UI_INDEX)).andExpect(status().isNotFound());
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({DemoController.class, ScopedController.class})
    static class TestApplication {
    }

    @RestController
    static class DemoController {

        @GetMapping(ITEMS_PATH)
        @RequireScope(SCOPE_READ)
        String items() {
            return "items";
        }

        @GetMapping(PAGED_PATH)
        String pages(@Valid PageQuery pageQuery) {
            return "pages";
        }

        @GetMapping(INTERNAL_PATH)
        String internalItems() {
            return "internal";
        }

        @GetMapping(HEALTH_PATH)
        String health() {
            return "up";
        }

        @GetMapping(PUBLIC_PATH)
        @PublicEndpoint
        String publicItems() {
            return "public";
        }
    }

    @RestController
    @RequireScope(SCOPE_READ)
    static class ScopedController {

        @PostMapping(SCOPED_PATH)
        @RequireScope(SCOPE_WRITE)
        String scoped() {
            return "scoped";
        }
    }
}
