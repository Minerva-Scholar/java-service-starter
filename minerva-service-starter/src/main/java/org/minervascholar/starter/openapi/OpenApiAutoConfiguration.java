package org.minervascholar.starter.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(GlobalOpenApiCustomizer.class)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
public class OpenApiAutoConfiguration {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    @ConditionalOnMissingBean
    public PlatformOpenApiCustomizer platformOpenApiCustomizer(@Value("${spring.application.name}") String service) {
        return new PlatformOpenApiCustomizer(service);
    }

    @Bean
    @ConditionalOnMissingBean
    public EndpointAccessOperationCustomizer endpointAccessOperationCustomizer() {
        return new EndpointAccessOperationCustomizer();
    }

    public static class PlatformOpenApiCustomizer implements GlobalOpenApiCustomizer {

        private final String service;

        public PlatformOpenApiCustomizer(String service) {
            this.service = service;
        }

        @Override
        public void customise(OpenAPI openApi) {
            Info info = openApi.getInfo() == null ? new Info() : openApi.getInfo();
            openApi.setInfo(info.title(service + " API"));
            openApi.setServers(List.of(new Server().url("/")));
            Components components = openApi.getComponents() == null ? new Components() : openApi.getComponents();
            components.addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP)
                    .scheme("bearer")
                    .bearerFormat("JWT"));
            openApi.setComponents(components);
            openApi.setSecurity(List.of(new SecurityRequirement().addList(BEARER_SCHEME)));
        }
    }
}
