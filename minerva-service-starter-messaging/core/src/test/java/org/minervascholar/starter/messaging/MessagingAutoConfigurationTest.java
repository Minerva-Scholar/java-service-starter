package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.commons.util.ExceptionUtils;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.ClassUtils;

class MessagingAutoConfigurationTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String KEY = "7";
    private static final Message MESSAGE = Message.of("people.affiliation.activated", KEY, Map.of("personId", 7));
    private static final MessageConsumer CONSUMER =
            MessageConsumer.of(TOPIC).on("people.affiliation.activated", Map.class, message -> { });
    private static final String KAFKA_CLIENT = "org.apache.kafka.clients.producer.Producer";

    private static final MessageTopic PROTECTED_TOPIC = TOPIC.protectedContent();
    private static final TopicDeclaration PROTECTED_DECLARATION =
            TopicDeclaration.of(PROTECTED_TOPIC).withRetention(Duration.ofHours(24));
    private static final String CURRENT_KEY = "minerva.messaging.secret-keys.[people.affiliation.v1].current=";
    private static final String KEYS = "minerva.messaging.secret-keys.[people.affiliation.v1].keys=";
    private static final String KEY_ID = "2026-12";
    private static final String SECRET_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    private static final String KEY_FRAGMENT = SECRET_KEY.substring(8, 24);

    private final List<String> sentKeys = new ArrayList<>();
    private final List<String> sentBodies = new ArrayList<>();
    private final ApplicationContextRunner withoutTool = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class, MessagingAutoConfiguration.class))
            .withPropertyValues("spring.application.name=people");
    private final ApplicationContextRunner withTool = withoutTool
            .withBean(MessageTransport.class, () -> (topic, key, body) -> {
                sentKeys.add(key);
                sentBodies.add(new String(body, StandardCharsets.UTF_8));
            });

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
    void encryptsWithTheKeysOfTheConfiguration() {
        withTool.withPropertyValues(CURRENT_KEY + "2027-03", KEYS + "2026-12=" + SECRET_KEY + ",2027-03=" + SECRET_KEY)
                .withBean(TopicDeclaration.class, () -> PROTECTED_DECLARATION)
                .run(context -> {
                    context.getBean(MessagePublisher.class).publish(PROTECTED_TOPIC, MESSAGE);

                    assertThat(sentBodies).singleElement().asString()
                            .contains("\"keyId\":\"2027-03\"")
                            .doesNotContain("personId");
                });
    }

    @Test
    void doesNotStartWithAProtectedTopicWithoutAKey() {
        withTool.withBean(TopicDeclaration.class, () -> PROTECTED_DECLARATION).run(context ->
                assertThat(context).getFailure().rootCause().hasMessageContaining(TOPIC.name()).hasMessageContaining("no key"));
        withTool.withPropertyValues(CURRENT_KEY, KEYS).run(context ->
                assertThat(context).getFailure().rootCause().hasMessageContaining(TOPIC.name()).hasMessageContaining("no key"));
    }

    @Test
    void doesNotStartWithAProtectedTopicThatKeepsMessagesForTheDefaultTime() {
        withTool.withPropertyValues(CURRENT_KEY + "2026-12", KEYS + "2026-12=" + SECRET_KEY)
                .withBean(TopicDeclaration.class, () -> TopicDeclaration.of(PROTECTED_TOPIC))
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining(TOPIC.name())
                        .hasMessageContaining("retention"));
    }

    @Test
    void doesNotStartWithTwoConsumersOfTheSameTopic() {
        withTool.withBean("first", MessageConsumer.class, () -> CONSUMER)
                .withBean("second", MessageConsumer.class, () -> CONSUMER)
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining(TOPIC.name())
                        .hasMessageContaining("more than one"));
    }

    @Test
    void doesNotStartWithAConsumerThatHandlesNothing() {
        withTool.withBean(MessageConsumer.class, () -> MessageConsumer.of(TOPIC)).run(context ->
                assertThat(context).getFailure().rootCause().hasMessageContaining("handles nothing"));
    }

    @Test
    void doesNotStartWithTheConsumerOfAProtectedTopicWithoutAKey() {
        withTool.withBean(MessageConsumer.class, () -> MessageConsumer.of(PROTECTED_TOPIC)
                        .on("people.affiliation.activated", Map.class, message -> { }))
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining(TOPIC.name())
                        .hasMessageContaining("no key"));
    }

    @Test
    void doesNotStartWithATopicWithoutBrackets() {
        withTool.withPropertyValues(
                        "minerva.messaging.secret-keys.people.affiliation.v1.current=" + KEY_ID,
                        "minerva.messaging.secret-keys.people.affiliation.v1.keys=" + KEY_ID + "=" + SECRET_KEY)
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining("brackets"));
    }

    @Test
    void doesNotStartWhenADeclaredTopicHasAKeyAndIsNotProtected() {
        withTool.withPropertyValues(CURRENT_KEY + KEY_ID, KEYS + KEY_ID + "=" + SECRET_KEY)
                .withBean(TopicDeclaration.class, () -> TopicDeclaration.of(TOPIC))
                .run(context -> assertThat(context).getFailure().rootCause()
                        .hasMessageContaining(TOPIC.name())
                        .hasMessageContaining("protectedContent()"));
    }

    @ParameterizedTest
    @ValueSource(strings = {SECRET_KEY, KEY_ID + SECRET_KEY, KEY_ID + "=" + SECRET_KEY + SECRET_KEY})
    @ExtendWith(OutputCaptureExtension.class)
    void doesNotShowAnInvalidKeyWhenTheApplicationFailsToStart(String keys, CapturedOutput output) {
        SpringApplicationBuilder application = new SpringApplicationBuilder(MessagingAutoConfiguration.class)
                .web(WebApplicationType.NONE)
                .properties("spring.application.name=people", CURRENT_KEY + KEY_ID, KEYS + keys);

        assertThatException().isThrownBy(application::run).satisfies(failure ->
                assertThat(ExceptionUtils.readStackTrace(failure)).contains(TOPIC.name()).doesNotContain(KEY_FRAGMENT));
        assertThat(output).contains(TOPIC.name()).doesNotContain(KEY_FRAGMENT);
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
