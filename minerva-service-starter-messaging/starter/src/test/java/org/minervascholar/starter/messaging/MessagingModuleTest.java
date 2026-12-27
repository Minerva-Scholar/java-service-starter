package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class MessagingModuleTest {

    private static final String TOOL_SCOPE =
            "/project/dependencies/dependency[artifactId='minerva-service-starter-messaging-kafka']/scope";

    @Test
    void bringsEverythingAServiceNeeds() {
        new WebApplicationContextRunner()
                .withUserConfiguration(ServiceConfiguration.class)
                .withPropertyValues("spring.application.name=people")
                .run(context -> assertThat(context)
                        .hasSingleBean(MessagePublisher.class)
                        .hasSingleBean(MessagingAvailability.class));
    }

    @Test
    void explainsThatTheTablesNeedADatabase() {
        new WebApplicationContextRunner()
                .withUserConfiguration(ServiceConfiguration.class)
                .withPropertyValues("spring.application.name=people", "minerva.messaging.outbox.enabled=true")
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining("need the database of the service"));
    }

    @Test
    void hidesTheToolFromTheCodeOfTheService() throws Exception {
        var pom = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(Path.of("pom.xml").toFile());

        assertThat(XPathFactory.newInstance().newXPath().evaluate(TOOL_SCOPE, pom)).isEqualTo("runtime");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class ServiceConfiguration {
    }
}
