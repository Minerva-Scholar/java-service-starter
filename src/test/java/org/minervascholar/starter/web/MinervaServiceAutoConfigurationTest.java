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

    private static final String[] DATABASE_PACKAGES = {
            "org.springframework.dao", "org.springframework.transaction", "org.springframework.jdbc", "com.zaxxer.hikari"
    };

    private final WebApplicationContextRunner webContextRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MinervaServiceAutoConfiguration.class));

    private final ApplicationContextRunner nonWebContextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MinervaServiceAutoConfiguration.class));

    @Test
    void registersDefaultWebBeansInServletApplication() {
        webContextRunner.run(context -> {
            assertThat(context).hasSingleBean(RequestContextExtractor.class);
            assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
        });
    }

    @Test
    void backsOffWhenCustomBeansAreDefined() {
        webContextRunner
                .withUserConfiguration(CustomBeansConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(RequestContextExtractor.class);
                    assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
                    assertThat(context.getBean(RequestContextExtractor.class))
                            .isInstanceOf(CustomRequestContextExtractor.class);
                    assertThat(context.getBean(DefaultProblemExceptionHandler.class))
                            .isInstanceOf(CustomProblemExceptionHandler.class);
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
    void registersDatabaseHandlerAsDefaultWhenSpringTxIsPresent() {
        webContextRunner.run(context -> {
            assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
            assertThat(context).hasSingleBean(DatabaseProblemExceptionHandler.class);
        });
    }

    @Test
    void backsOffDatabaseHandlerWhenServiceDefinesItsOwn() {
        webContextRunner
                .withUserConfiguration(CustomBeansConfiguration.class)
                .run(context -> assertThat(context).doesNotHaveBean(DatabaseProblemExceptionHandler.class));
    }

    @Test
    void skipsDatabaseHandlersWithoutDatabaseLibraries() {
        webContextRunner
                .withClassLoader(new FilteredClassLoader(DATABASE_PACKAGES))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(DatabaseProblemExceptionHandler.class);
                    assertThat(context).doesNotHaveBean(DataIntegrityProblemExceptionHandler.class);
                    assertThat(context).hasSingleBean(DefaultProblemExceptionHandler.class);
                });
    }

    @Test
    void doesNotRegisterBeansOutsideServletWebApplication() {
        nonWebContextRunner.run(context -> {
            assertThat(context).doesNotHaveBean(RequestContextExtractor.class);
            assertThat(context).doesNotHaveBean(DefaultProblemExceptionHandler.class);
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
    }

    static class CustomRequestContextExtractor extends RequestContextExtractor {
    }

    static class CustomProblemExceptionHandler extends DefaultProblemExceptionHandler {
    }
}
