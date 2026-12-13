package org.minervascholar.starter.access;

import org.minervascholar.starter.openapi.OpenApiEnvironmentPostProcessor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@AutoConfiguration(afterName = "org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AccessPolicyAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AccessPolicyProvider accessPolicyProvider(
            @Value("${spring.application.name}") String service,
            @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping,
            Environment environment
    ) {
        return new AccessPolicyProvider(service, handlerMapping.getHandlerMethods(), docsPublic(environment));
    }

    @Bean
    @ConditionalOnMissingBean
    public AccessPolicyController accessPolicyController(AccessPolicyProvider accessPolicyProvider) {
        return new AccessPolicyController(accessPolicyProvider);
    }

    private static boolean docsPublic(Environment environment) {
        return environment.matchesProfiles(OpenApiEnvironmentPostProcessor.DEV_PROFILE)
                && environment.getProperty(OpenApiEnvironmentPostProcessor.API_DOCS_ENABLED_PROPERTY, Boolean.class, false);
    }
}
