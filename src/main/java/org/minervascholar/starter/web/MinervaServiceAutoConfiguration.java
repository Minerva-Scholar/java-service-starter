package org.minervascholar.starter.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class MinervaServiceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public RequestContextExtractor requestContextExtractor() {
        return new RequestContextExtractor();
    }

    @Bean
    @ConditionalOnMissingBean
    public DefaultProblemExceptionHandler defaultProblemExceptionHandler() {
        return new DefaultProblemExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public RequireScopeInterceptor requireScopeInterceptor(RequestContextExtractor requestContextExtractor) {
        return new RequireScopeInterceptor(requestContextExtractor);
    }

    @Bean
    public WebMvcConfigurer requireScopeWebMvcConfigurer(RequireScopeInterceptor requireScopeInterceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(requireScopeInterceptor);
            }
        };
    }
}
