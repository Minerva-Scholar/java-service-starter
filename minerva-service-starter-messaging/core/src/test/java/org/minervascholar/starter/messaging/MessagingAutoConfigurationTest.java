package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.ClassUtils;

class MessagingAutoConfigurationTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String KEY = "7";
    private static final Message MESSAGE = Message.of("people.affiliation.activated", KEY, Map.of("personId", 7));
    private static final String KAFKA_CLIENT = "org.apache.kafka.clients.producer.Producer";

    private final List<String> sentKeys = new ArrayList<>();
    private final ApplicationContextRunner withoutTool = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MessagingAutoConfiguration.class))
            .withPropertyValues("spring.application.name=people");
    private final ApplicationContextRunner withTool = withoutTool
            .withBean(MessageTransport.class, () -> (topic, key, body) -> sentKeys.add(key));

    @AfterEach
    void leaveTheTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void publishesThroughAnyTool() {
        withTool.run(context -> {
            context.getBean(MessagePublisher.class).publish(TOPIC, MESSAGE);

            assertThat(sentKeys).containsExactly(KEY);
        });
    }

    @Test
    void refusesToPublishInsideATransaction() {
        withTool.run(context -> {
            TransactionSynchronizationManager.setActualTransactionActive(true);

            assertThatIllegalStateException()
                    .isThrownBy(() -> context.getBean(MessagePublisher.class).publish(TOPIC, MESSAGE));
            assertThat(sentKeys).isEmpty();
        });
    }

    @Test
    void separatesTheInstallationsByPrefix() {
        withTool.run(context -> assertThat(context.getBean(TopicNames.class).onServer(TOPIC)).isEqualTo(TOPIC.name()));
        withTool.withPropertyValues("minerva.messaging.topic-prefix=insta").run(context ->
                assertThat(context.getBean(TopicNames.class).onServer(TOPIC)).isEqualTo("insta." + TOPIC.name()));
    }

    @Test
    void refusesTwoDeclarationsOfTheSameTopic() {
        withTool.withBean("first", TopicDeclaration.class, () -> TopicDeclaration.of(TOPIC))
                .withBean("second", TopicDeclaration.class, () -> TopicDeclaration.of(TOPIC).withParallelism(1))
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining(TOPIC.name())
                        .hasMessageContaining("more than once"));
    }

    @Test
    void doesNotStartWithoutATool() {
        withoutTool.run(context -> assertThat(context).getFailure()
                .rootCause()
                .isInstanceOf(NoSuchBeanDefinitionException.class)
                .hasMessageContaining(MessageTransport.class.getName()));
    }

    @Test
    void doesNotBringTheLibraryOfATool() {
        assertThat(ClassUtils.isPresent(KAFKA_CLIENT, getClass().getClassLoader())).isFalse();
    }
}
