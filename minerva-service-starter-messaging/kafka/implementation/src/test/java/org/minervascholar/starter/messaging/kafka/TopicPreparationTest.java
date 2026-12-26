package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.web.ServiceUnavailableException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TopicPreparationTest {

    private static final Duration LIMIT = Duration.ofSeconds(30);
    private static final Duration SHORT_RETENTION = Duration.ofSeconds(6);
    private static final short ONE_REPLICA = 1;
    private static final String VERB = "changed";
    private static final String PREFIX_PROPERTY = "minerva.messaging.topic-prefix=";

    private final Admin admin = KafkaTestServer.admin(KafkaTestServer.address());
    private final MessageTopic topic = MessageTopic.events(KafkaTestServer.uniqueName("affiliation"));

    @AfterEach
    void closeAdmin() {
        admin.close();
    }

    @Test
    void createsTheDeclaredTopic() {
        declaring(TopicDeclaration.of(topic)).run(context -> {
            awaitTopic(topic.name());

            assertThat(KafkaTestServer.partitions(admin, topic.name())).isEqualTo(3);
            assertConfig(topic.name(), TopicConfig.RETENTION_MS_CONFIG, Duration.ofDays(7));
            assertConfig(topic.name(), TopicConfig.SEGMENT_MS_CONFIG, Duration.ofHours(7));
            assertUnlimitedSize(topic.name());
        });
    }

    @Test
    void createsWithTheDeclaredParallelismAndRetention() {
        declaring(TopicDeclaration.of(topic).withParallelism(5).withRetention(Duration.ofHours(24))).run(context -> {
            awaitTopic(topic.name());

            assertThat(KafkaTestServer.partitions(admin, topic.name())).isEqualTo(5);
            assertConfig(topic.name(), TopicConfig.RETENTION_MS_CONFIG, Duration.ofHours(24));
            assertConfig(topic.name(), TopicConfig.SEGMENT_MS_CONFIG, Duration.ofHours(1));
        });
    }

    @Test
    void adjustsTheRetentionAndKeepsThePartitionsOfAnExistingTopic() throws Exception {
        admin.createTopics(List.of(new NewTopic(topic.name(), 1, ONE_REPLICA))).all().get();
        awaitTopic(topic.name());

        declaring(TopicDeclaration.of(topic).withRetention(Duration.ofHours(24))).run(context -> {
            await().atMost(LIMIT).untilAsserted(() ->
                    assertConfig(topic.name(), TopicConfig.RETENTION_MS_CONFIG, Duration.ofHours(24)));

            assertConfig(topic.name(), TopicConfig.SEGMENT_MS_CONFIG, Duration.ofHours(1));
            assertUnlimitedSize(topic.name());
            assertThat(KafkaTestServer.partitions(admin, topic.name())).isEqualTo(1);
        });
    }

    @Test
    void separatesInstallationsOnTheSameServer() {
        declaring(TopicDeclaration.of(topic)).withPropertyValues(PREFIX_PROPERTY + "insta").run(first ->
                declaring(TopicDeclaration.of(topic)).withPropertyValues(PREFIX_PROPERTY + "instb").run(second -> {
                    awaitTopic("insta." + topic.name());
                    awaitTopic("instb." + topic.name());

                    publish(first.getBean(MessagePublisher.class));

                    assertThat(KafkaTestServer.readAll(KafkaTestServer.address(), "insta." + topic.name())).hasSize(1);
                    assertThat(KafkaTestServer.readAll(KafkaTestServer.address(), "instb." + topic.name())).isEmpty();
                    assertThat(KafkaTestServer.exists(admin, topic.name())).isFalse();
                }));
    }

    @Test
    void removesExpiredMessagesWhileNewOnesKeepArriving() {
        declaring(TopicDeclaration.of(topic).withParallelism(1).withRetention(SHORT_RETENTION)).run(context -> {
            awaitTopic(topic.name());

            await().atMost(LIMIT).pollInterval(Duration.ofMillis(200)).until(() -> {
                publish(context.getBean(MessagePublisher.class));
                return KafkaTestServer.firstOffset(KafkaTestServer.address(), topic.name()) > 0;
            });
        });
    }

    @Test
    void verifiesThatTheTopicAcceptsMessages() throws Exception {
        MessageTopic missing = MessageTopic.events(KafkaTestServer.uniqueName("missing"));
        MessageTopic withoutReplicas = MessageTopic.events(KafkaTestServer.uniqueName("replicas"));
        admin.createTopics(List.of(new NewTopic(withoutReplicas.name(), 1, ONE_REPLICA)
                .configs(Map.of(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, "2")))).all().get();

        declaring(TopicDeclaration.of(topic)).run(context -> {
            awaitTopic(topic.name());
            MessagingAvailability availability = context.getBean(MessagingAvailability.class);

            availability.requireAvailable(topic);
            for (MessageTopic unavailable : List.of(missing, withoutReplicas)) {
                assertThatExceptionOfType(ServiceUnavailableException.class)
                        .isThrownBy(() -> availability.requireAvailable(unavailable));
            }
            assertThat(KafkaTestServer.exists(admin, missing.name())).isFalse();
        });
    }

    private static ApplicationContextRunner declaring(TopicDeclaration declaration) {
        return KafkaTestServer.contextRunner().withBean("declaration", TopicDeclaration.class, () -> declaration);
    }

    private void publish(MessagePublisher publisher) {
        publisher.publish(topic, Message.of(KafkaTestServer.eventType(topic, VERB), "7", Map.of("number", 1)));
    }

    private void awaitTopic(String name) {
        await().atMost(LIMIT).until(() -> KafkaTestServer.exists(admin, name));
    }

    private void assertUnlimitedSize(String name) throws Exception {
        assertThat(KafkaTestServer.config(admin, name).get(TopicConfig.RETENTION_BYTES_CONFIG).value()).isEqualTo("-1");
    }

    private void assertConfig(String name, String config, Duration expected) throws Exception {
        assertThat(KafkaTestServer.config(admin, name).get(config).value())
                .isEqualTo(Long.toString(expected.toMillis()));
    }
}
