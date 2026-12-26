package org.minervascholar.starter.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class OpenApiEnvironmentPostProcessorTest {

    private static final String SERVICE = "spaces";
    private static final String API_DOCS_ENABLED = "springdoc.api-docs.enabled";
    private static final String SWAGGER_UI_ENABLED = "springdoc.swagger-ui.enabled";
    private static final String API_DOCS_PATH = "springdoc.api-docs.path";
    private static final String SWAGGER_UI_PATH = "springdoc.swagger-ui.path";
    private static final String FIRST_GROUP = "springdoc.group-configs[0].";
    private static final String SECOND_GROUP = "springdoc.group-configs[1].";
    private static final String FLAT_PARAM_OBJECT = "springdoc.default-flat-param-object";
    private static final String INFO_VERSION = "open-api.info.version";
    private static final String CUSTOM_DOCS_PATH = "/custom/openapi";

    private final OpenApiEnvironmentPostProcessor postProcessor = new OpenApiEnvironmentPostProcessor();

    @Test
    void enablesDocsUnderServicePrefixWithDevProfile() {
        MockEnvironment environment = environment(true);

        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty(API_DOCS_ENABLED, Boolean.class)).isTrue();
        assertThat(environment.getProperty(SWAGGER_UI_ENABLED, Boolean.class)).isTrue();
        assertThat(environment.getProperty(API_DOCS_PATH)).isEqualTo("/spaces/docs/openapi");
        assertThat(environment.getProperty(SWAGGER_UI_PATH)).isEqualTo("/spaces/docs/swagger-ui");
        assertThat(environment.getProperty(FIRST_GROUP + "group")).isEqualTo("v1");
        assertThat(environment.getProperty(FIRST_GROUP + "paths-to-match")).isEqualTo("/spaces/v1/**");
        assertThat(environment.getProperty(FIRST_GROUP + "paths-to-exclude")).isEqualTo("/spaces/v1/internal/**");
        assertThat(environment.getProperty(FLAT_PARAM_OBJECT, Boolean.class)).isTrue();
    }

    @Test
    void disablesDocsWithoutDevProfile() {
        MockEnvironment environment = environment(false);

        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty(API_DOCS_ENABLED, Boolean.class)).isFalse();
        assertThat(environment.getProperty(SWAGGER_UI_ENABLED, Boolean.class)).isFalse();
        assertThat(environment.getProperty(API_DOCS_PATH)).isNull();
    }

    @Test
    void disablesDocsWithoutApplicationName() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(OpenApiEnvironmentPostProcessor.DEV_PROFILE);

        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty(API_DOCS_ENABLED, Boolean.class)).isFalse();
    }

    @Test
    void createsOneGroupPerConfiguredApiVersion() {
        MockEnvironment environment = environment(true);
        environment.setProperty(OpenApiEnvironmentPostProcessor.API_VERSIONS_PROPERTY, "v1, v2");

        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty(FIRST_GROUP + "group")).isEqualTo("v1");
        assertThat(environment.getProperty(SECOND_GROUP + "group")).isEqualTo("v2");
        assertThat(environment.getProperty(SECOND_GROUP + "paths-to-match")).isEqualTo("/spaces/v2/**");
        assertThat(environment.getProperty(FIRST_GROUP + INFO_VERSION)).isEqualTo("v1");
        assertThat(environment.getProperty(SECOND_GROUP + INFO_VERSION)).isEqualTo("v2");
    }

    @Test
    void keepsPropertiesDefinedByTheService() {
        MockEnvironment environment = environment(true);
        environment.setProperty(API_DOCS_PATH, CUSTOM_DOCS_PATH);

        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty(API_DOCS_PATH)).isEqualTo(CUSTOM_DOCS_PATH);
    }

    private static MockEnvironment environment(boolean devProfile) {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.application.name", SERVICE);
        if (devProfile) {
            environment.setActiveProfiles(OpenApiEnvironmentPostProcessor.DEV_PROFILE);
        }
        return environment;
    }
}
