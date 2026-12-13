package org.minervascholar.starter.openapi;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

public class OpenApiEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String DEV_PROFILE = "dev";
    public static final String API_VERSIONS_PROPERTY = "minerva.openapi.api-versions";
    public static final String DEFAULT_API_VERSIONS = "v1";
    public static final String API_DOCS_ENABLED_PROPERTY = "springdoc.api-docs.enabled";

    private static final String PROPERTY_SOURCE_NAME = "minervaOpenApiDefaults";
    private static final String APPLICATION_NAME_PROPERTY = "spring.application.name";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String service = environment.getProperty(APPLICATION_NAME_PROPERTY);
        boolean enabled = StringUtils.hasText(service)
                && Arrays.asList(environment.getActiveProfiles()).contains(DEV_PROFILE);

        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put(API_DOCS_ENABLED_PROPERTY, enabled);
        defaults.put("springdoc.swagger-ui.enabled", enabled);
        if (enabled) {
            defaults.put("springdoc.api-docs.path", "/" + service + "/docs/openapi");
            defaults.put("springdoc.swagger-ui.path", "/" + service + "/docs/swagger-ui");
            defaults.put("springdoc.default-flat-param-object", true);
            List<String> versions = apiVersions(environment);
            for (int index = 0; index < versions.size(); index++) {
                String version = versions.get(index);
                String prefix = "springdoc.group-configs[" + index + "].";
                defaults.put(prefix + "group", version);
                defaults.put(prefix + "open-api.info.version", version);
                defaults.put(prefix + "paths-to-match", "/" + service + "/" + version + "/**");
                defaults.put(prefix + "paths-to-exclude", "/" + service + "/" + version + "/internal/**");
            }
        }
        environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
    }

    private static List<String> apiVersions(ConfigurableEnvironment environment) {
        String configured = environment.getProperty(API_VERSIONS_PROPERTY, DEFAULT_API_VERSIONS);
        return Arrays.stream(StringUtils.commaDelimitedListToStringArray(configured))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
