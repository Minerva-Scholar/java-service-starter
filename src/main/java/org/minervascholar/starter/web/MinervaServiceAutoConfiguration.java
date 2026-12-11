package org.minervascholar.starter.web;

import java.util.List;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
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
    @ConditionalOnMissingBean
    public RequestContextArgumentResolver requestContextArgumentResolver(
            RequestContextExtractor requestContextExtractor
    ) {
        return new RequestContextArgumentResolver(requestContextExtractor);
    }

    @Bean
    @ConditionalOnMissingBean
    public ObservabilityContextFilter observabilityContextFilter(RequestContextExtractor requestContextExtractor) {
        return new ObservabilityContextFilter(requestContextExtractor);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.dao.DataIntegrityViolationException")
    static class DataIntegrityConfiguration {

        @Bean
        @ConditionalOnMissingBean
        DataIntegrityProblemExceptionHandler dataIntegrityProblemExceptionHandler() {
            return new DataIntegrityProblemExceptionHandler();
        }
    }

    @Bean
    public WebMvcConfigurer minervaWebMvcConfigurer(
            RequireScopeInterceptor requireScopeInterceptor,
            RequestContextArgumentResolver requestContextArgumentResolver
    ) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(requireScopeInterceptor);
            }

            @Override
            public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(requestContextArgumentResolver);
            }
        };
    }
}
