package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.assertj.core.api.ThrowingConsumer;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.minervascholar.starter.messaging.EnvelopeSerializer;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.web.RequestIdFilter;
import org.minervascholar.starter.web.ServiceUnavailableException;
import org.slf4j.MDC;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

class MessagePublicationTest {

    private static final Duration STARTUP_LIMIT = Duration.ofSeconds(20);
    private static final String VERB = "changed";
    private static final String REQUEST_ID = "request-1";
    private static final int KEYS = 5;
    private static final int MESSAGES = 50;
    private static final String IGNORE_KEYS_PROPERTY =
            "spring.kafka.producer.properties.partitioner.ignore.keys=true";
    // Faixa reservada para documentação (RFC 5737): nenhuma máquina responde nela.
    private static final String UNREACHABLE_ADDRESS = "192.0.2.1:9092";

    private final MessageTopic topic = MessageTopic.events(KafkaTestServer.uniqueName("affiliation"));

    @Test
    void publishesWithTheKeyAndTheRequestId() {
        run(context -> {
            MDC.put(RequestIdFilter.MDC_REQUEST_ID, REQUEST_ID);
            try {
                publisher(context).publish(topic, message("7", 1));
            } finally {
                MDC.remove(RequestIdFilter.MDC_REQUEST_ID);
            }

            assertThat(read()).singleElement().satisfies(record -> {
                assertThat(record.key()).isEqualTo("7");
                var envelope = JsonMapper.builder().build().readTree(record.value());
                assertThat(envelope.get("producer").asString()).isEqualTo(KafkaTestServer.SERVICE);
                assertThat(envelope.get("correlationId").asString()).isEqualTo(REQUEST_ID);
            });
        });
    }

    @Test
    void keepsTheOrderOfEachKeyWhateverTheConfiguration() {
        run(KafkaTestServer.contextRunner().withPropertyValues(IGNORE_KEYS_PROPERTY), context -> {
            IntStream.range(0, MESSAGES).forEach(number ->
                    publisher(context).publish(topic, message("key-" + number % KEYS, number)));

            List<ConsumerRecord<String, String>> records = read();
            assertThat(records).hasSize(MESSAGES);
            IntStream.range(0, KEYS).forEach(key -> {
                List<ConsumerRecord<String, String>> ofKey = records.stream()
                        .filter(record -> record.key().equals("key-" + key))
                        .toList();
                assertThat(ofKey).extracting(ConsumerRecord::partition).containsOnly(ofKey.getFirst().partition());
                assertThat(ofKey).extracting(MessagePublicationTest::number)
                        .containsExactlyElementsOf(IntStream.range(0, MESSAGES).filter(n -> n % KEYS == key).boxed().toList());
            });
        });
    }

    @Test
    void doesNotCreateAMissingTopic() {
        KafkaTestServer.contextRunner().run(context -> {
            assertThatExceptionOfType(ServiceUnavailableException.class)
                    .isThrownBy(() -> publisher(context).publish(topic, message("7", 1)));

            try (Admin admin = KafkaTestServer.admin(KafkaTestServer.address())) {
                assertThat(KafkaTestServer.exists(admin, topic.name())).isFalse();
            }
        });
    }

    @Test
    void refusesToPublishInsideATransaction() {
        run(context -> {
            TransactionTemplate transaction = new TransactionTemplate(new NoOpTransactionManager());

            assertThatIllegalStateException().isThrownBy(() -> transaction.executeWithoutResult(
                    status -> publisher(context).publish(topic, message("7", 1))));
            assertThat(read()).isEmpty();
        });
    }

    @Test
    void publishesTheLargestAcceptedMessage() {
        run(context -> {
            int envelope = 600;
            publisher(context).publish(topic, Message.of(
                    KafkaTestServer.eventType(topic, VERB),
                    "7",
                    Map.of("text", "x".repeat(EnvelopeSerializer.MAX_MESSAGE_BYTES - envelope))
            ));

            assertThat(read()).hasSize(1);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"SCRAM-SHA-512", ""})
    void connectsWithTheVariablesOfTheComposeWithoutAuthentication(String mechanism) {
        Map<String, Object> variables = Map.of(
                "SPRING_KAFKA_BOOTSTRAP_SERVERS", KafkaTestServer.address(),
                "SPRING_KAFKA_SECURITY_PROTOCOL", "PLAINTEXT",
                "SPRING_KAFKA_PROPERTIES_SASL_MECHANISM", mechanism,
                "SPRING_KAFKA_PROPERTIES_SASL_JAAS_CONFIG", ""
        );
        run(KafkaTestServer.contextRunner("ignored:1").withInitializer(context -> context.getEnvironment()
                .getPropertySources()
                .addFirst(new SystemEnvironmentPropertySource("test-systemEnvironment", variables))), context -> {
            publisher(context).publish(topic, message("7", 1));
            context.getBean(MessagingAvailability.class).requireAvailable(topic);

            assertThat(read()).hasSize(1);
        });
    }

    @RepeatedTest(3)
    void publishesWithOneOfTheAddressesUnreachable() {
        run(KafkaTestServer.contextRunner(UNREACHABLE_ADDRESS + "," + KafkaTestServer.address()), context -> {
            publisher(context).publish(topic, message("7", 1));
            context.getBean(MessagingAvailability.class).requireAvailable(topic);

            assertThat(read()).hasSize(1);
        });
    }

    @Test
    void usesTheConnectionDetailsOfSpringBoot() {
        KafkaConnectionDetails details = () -> List.of(KafkaTestServer.address());

        run(KafkaTestServer.contextRunner("ignored:1").withBean(KafkaConnectionDetails.class, () -> details), context -> {
            publisher(context).publish(topic, message("7", 1));

            assertThat(read()).hasSize(1);
        });
    }

    private void run(ThrowingConsumer<ApplicationContext> test) {
        run(KafkaTestServer.contextRunner(), test);
    }

    private void run(ApplicationContextRunner runner, ThrowingConsumer<ApplicationContext> test) {
        runner.withBean(TopicDeclaration.class, () -> TopicDeclaration.of(topic)).run(context -> {
            assertThat(context).hasNotFailed();
            try (Admin admin = KafkaTestServer.admin(KafkaTestServer.address())) {
                await().atMost(STARTUP_LIMIT).until(() -> KafkaTestServer.exists(admin, topic.name()));
            }
            test.accept(context);
        });
    }

    private List<ConsumerRecord<String, String>> read() {
        return new ArrayList<>(KafkaTestServer.readAll(KafkaTestServer.address(), topic.name()));
    }

    private Message message(String key, int number) {
        return Message.of(KafkaTestServer.eventType(topic, VERB), key, Map.of("number", number));
    }

    private static int number(ConsumerRecord<String, String> record) {
        return JsonMapper.builder().build().readTree(record.value()).get("payload").get("number").asInt();
    }

    private static MessagePublisher publisher(ApplicationContext context) {
        return context.getBean(MessagePublisher.class);
    }

    private static final class NoOpTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
