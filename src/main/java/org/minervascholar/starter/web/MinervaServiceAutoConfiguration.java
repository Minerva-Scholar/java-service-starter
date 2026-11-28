package org.minervascholar.starter.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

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
}
