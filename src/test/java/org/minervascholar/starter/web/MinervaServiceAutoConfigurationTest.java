package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;

class MinervaServiceAutoConfigurationTest {

    private final WebApplicationContextRunner webContextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MinervaServiceAutoConfiguration.class));

    private final ApplicationContextRunner nonWebContextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MinervaServiceAutoConfiguration.class));

    @Test
    void registersDefaultWebBeansInServletApplication() {
        webContextRunner.run(context -> {
            assertThat(context).hasSingleBean(RequestContextExtractor.class);
            assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
            assertThat(context).hasSingleBean(RequireScopeInterceptor.class);
        });
    }

    @Test
    void backsOffWhenCustomBeansAreDefined() {
        webContextRunner
                .withUserConfiguration(CustomBeansConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(RequestContextExtractor.class);
                    assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
                    assertThat(context).hasSingleBean(RequireScopeInterceptor.class);
                    assertThat(context.getBean(RequestContextExtractor.class))
                            .isInstanceOf(CustomRequestContextExtractor.class);
                    assertThat(context.getBean(DefaultProblemExceptionHandler.class))
                            .isInstanceOf(CustomProblemExceptionHandler.class);
                    assertThat(context.getBean(RequireScopeInterceptor.class))
                            .isInstanceOf(CustomRequireScopeInterceptor.class);
                });
    }

    @Test
    void registersDataIntegrityHandlerWhenSpringTxIsPresent() {
        webContextRunner.run(context ->
                assertThat(context).hasSingleBean(DataIntegrityProblemExceptionHandler.class));
    }

    @Test
    void skipsDataIntegrityHandlerWithoutSpringTx() {
        webContextRunner
                .withClassLoader(new FilteredClassLoader(DataIntegrityViolationException.class))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(DataIntegrityProblemExceptionHandler.class);
                    assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
                });
    }

    @Test
    void doesNotRegisterBeansOutsideServletWebApplication() {
        nonWebContextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(RequestContextExtractor.class);
            assertThat(context).doesNotHaveBean(DefaultProblemExceptionHandler.class);
            assertThat(context).doesNotHaveBean(RequireScopeInterceptor.class);
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomBeansConfiguration {

        @Bean
        RequestContextExtractor customRequestContextExtractor() {
            return new CustomRequestContextExtractor();
        }

        @Bean
        DefaultProblemExceptionHandler customProblemExceptionHandler() {
            return new CustomProblemExceptionHandler();
        }

        @Bean
        RequireScopeInterceptor customRequireScopeInterceptor(RequestContextExtractor extractor) {
            return new CustomRequireScopeInterceptor(extractor);
        }
    }

    static class CustomRequestContextExtractor extends RequestContextExtractor {
    }

    static class CustomProblemExceptionHandler extends DefaultProblemExceptionHandler {
    }

    static class CustomRequireScopeInterceptor extends RequireScopeInterceptor {

        CustomRequireScopeInterceptor(RequestContextExtractor requestContextExtractor) {
            super(requestContextExtractor);
        }
    }
}
