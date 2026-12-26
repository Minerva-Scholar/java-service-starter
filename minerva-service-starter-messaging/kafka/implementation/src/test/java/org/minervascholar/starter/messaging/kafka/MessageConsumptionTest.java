package org.minervascholar.starter.messaging.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.internals.BuiltInPartitioner;
import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.minervascholar.starter.messaging.EnvelopeSerializer;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessageConsumer;
import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.MessageHandler;
import org.minervascholar.starter.messaging.MessageProcessor;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.MessagePublisher;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.MessagingProperties;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.RejectedMessageException;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.ProducerFactory;

@Timeout(60)
@ExtendWith(OutputCaptureExtension.class)
class MessageConsumptionTest {

    private static final Duration LIMIT = Duration.ofSeconds(30);
    private static final Duration OBSERVATION = Duration.ofSeconds(2);
    private static final Duration SHORT_STOP = Duration.ofSeconds(3);
    private static final Duration MAX_POLL_INTERVAL = Duration.ofSeconds(2);
    private static final Duration SLOW_HANDLING = Duration.ofSeconds(5);
    private static final String MAX_POLL_INTERVAL_PROPERTY =
            "spring.kafka.consumer.properties.max.poll.interval.ms=" + MAX_POLL_INTERVAL.toMillis();
    private static final String PREFIX_PROPERTY = "minerva.messaging.topic-prefix=";
    private static final String VERB = "changed";
    private static final short ONE_REPLICA = 1;
    private static final Duration PROTECTED_RETENTION = Duration.ofHours(24);
    private static final String KEY_ID = "2026-12";
    private static final String SECRET_KEY = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=";
    private static final String CONCURRENCY_PROPERTY = "minerva.messaging.consumer.concurrency=";
    private static final Duration RETRY_DELAY = Duration.ofMillis(50);
    private static final int PARTITIONS = 3;
    private static final int FAILING = 7;
    private static final int KEYS = 6;
    private static final int MESSAGES = 60;
    private static final int KAFKA_DEFAULT_MESSAGE_LIMIT = 1024 * 1024;
    private static final int RECORD_OVERHEAD = 1000;
    private static final int COMPRESSED_MESSAGE_BYTES = 40 * 1024 * 1024;

    private final String address = KafkaTestServer.address();
    private final Admin admin = KafkaTestServer.admin(address);
    private final MessageTopic topic = MessageTopic.events(KafkaTestServer.uniqueName("affiliation"));
    private final String deadLetterTopic = topic.name() + "." + KafkaTestServer.SERVICE + ".dlt";
    private final EnvelopeSerializer serializer = new EnvelopeSerializer("test", new PayloadProtection(Map.of()));
    private final List<Integer> handled = new CopyOnWriteArrayList<>();

    @AfterEach
    void closeAdmin() {
        admin.close();
    }

    @Test
    void waitsForATopicCreatedAfterTheConsumer() {
        consuming(recording()).run(context -> {
            await().during(OBSERVATION).atMost(LIMIT).until(() ->
                    !KafkaTestServer.exists(admin, topic.name()) && !KafkaTestServer.exists(admin, deadLetterTopic));

            createTopic(5, Map.of(TopicConfig.RETENTION_MS_CONFIG, "86400000"));
            publish("7", 1);

            await().atMost(LIMIT).untilAsserted(() -> assertThat(handled).containsExactly(1));
            assertThat(KafkaTestServer.partitions(admin, deadLetterTopic)).isEqualTo(1);
            assertRetention(deadLetterTopic, Duration.ofHours(24));
        });
    }

    @Test
    void givesTheDeadLettersOfAProtectedTopicItsRetention() throws Exception {
        MessageTopic protectedTopic = topic.protectedContent();
        createTopic(3, Map.of(TopicConfig.RETENTION_MS_CONFIG, "604800000"));
        admin.createTopics(List.of(new NewTopic(deadLetterTopic, 1, ONE_REPLICA))).all().get();
        await().atMost(LIMIT).until(() -> KafkaTestServer.exists(admin, deadLetterTopic));

        consumer(MessageConsumer.of(protectedTopic)
                .on(KafkaTestServer.eventType(topic, VERB), Changed.class, recording()))
                .withPropertyValues(
                        "minerva.messaging.secret-keys.[" + topic.name() + "].current=" + KEY_ID,
                        "minerva.messaging.secret-keys.[" + topic.name() + "].keys=" + KEY_ID + "=" + SECRET_KEY
                )
                .withBean(TopicDeclaration.class, () ->
                        TopicDeclaration.of(protectedTopic).withRetention(PROTECTED_RETENTION))
                .run(context -> await().atMost(LIMIT).untilAsserted(() -> {
                    assertRetention(topic.name(), PROTECTED_RETENTION);
                    assertRetention(deadLetterTopic, PROTECTED_RETENTION);
                }));
    }

    @Test
    void confirmsAMessageOnlyAfterItIsHandled() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        createTopic(1, Map.of());
        publish("7", 1);

        consuming(message -> {
            started.countDown();
            release.await();
            handled.add(message.payload().number());
        }).run(context -> {
            started.await();
            await().during(OBSERVATION).atMost(LIMIT).until(() -> confirmed() == 0);

            release.countDown();

            await().atMost(LIMIT).until(() -> confirmed() == 1);
            assertThat(handled).containsExactly(1);
        });
    }

    @Test
    void deliversAgainAMessageInterruptedByTheShutdown() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        createTopic(1, Map.of());
        publish("7", 1);

        consuming(message -> {
            started.countDown();
            new CountDownLatch(1).await();
        }).withUserConfiguration(ShortStopConfiguration.class).run(context -> started.await());
        assertThat(confirmed()).isZero();

        consuming(recording()).run(context ->
                await().atMost(LIMIT).untilAsserted(() -> assertThat(handled).containsExactly(1)));
        assertThat(KafkaTestServer.readAll(address, deadLetterTopic)).isEmpty();
    }

    @Test
    void finishesTheMessageInProgressBeforeStopping() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        createTopic(1, Map.of());
        publish("7", 1);

        consuming(message -> {
            started.countDown();
            Thread.sleep(OBSERVATION);
            handled.add(message.payload().number());
        }).run(context -> started.await());

        assertThat(handled).containsExactly(1);
        assertThat(confirmed()).isEqualTo(1);
    }

    @Test
    void handlesOnceAMessageSlowerThanTheLimitOfTheServer() throws Exception {
        createTopic(1, Map.of());
        publish("7", 1);
        publish("7", 2);

        consuming(message -> {
            if (message.payload().number() == 1) {
                Thread.sleep(SLOW_HANDLING);
            }
            handled.add(message.payload().number());
        }).withPropertyValues(MAX_POLL_INTERVAL_PROPERTY).run(context -> {
            await().atMost(LIMIT).until(() -> confirmed() == 2);
            assertThat(handled).containsExactly(1, 2);
        });
    }

    @Test
    void waitsBetweenAttemptsLongerThanTheLimitOfTheServer() throws Exception {
        List<Integer> attempts = new CopyOnWriteArrayList<>();
        createTopic(1, Map.of());
        publish("7", 1);

        consumer(MessageConsumer.of(topic).on(KafkaTestServer.eventType(topic, VERB), Changed.class, message -> {
            attempts.add(message.payload().number());
            if (attempts.size() == 1) {
                throw new IllegalStateException("temporary");
            }
        }).retry(SLOW_HANDLING)).withPropertyValues(MAX_POLL_INTERVAL_PROPERTY).run(context -> {
            await().atMost(LIMIT).until(() -> confirmed() == 1);
            assertThat(attempts).containsExactly(1, 1);
        });
    }

    @Test
    void dividesTheWorkWithAnotherInstanceWithoutRepeatingMessages() throws Exception {
        List<Integer> handledByTheOther = new CopyOnWriteArrayList<>();
        List<Integer> all = new CopyOnWriteArrayList<>();
        createTopic(3, Map.of());
        for (int number = 0; number < MESSAGES; number++) {
            publish("key-" + number % KEYS, number);
        }

        consuming(slowly(handled, all)).run(first -> {
            await().atMost(LIMIT).until(() -> handled.size() > 2);
            consuming(slowly(handledByTheOther, all)).run(second -> {
                await().atMost(LIMIT).until(() -> confirmed() == MESSAGES);

                assertThat(handledByTheOther).isNotEmpty();
                assertThat(all).containsExactlyInAnyOrderElementsOf(IntStream.range(0, MESSAGES).boxed().toList());
                IntStream.range(0, KEYS).forEach(key ->
                        assertThat(all).filteredOn(number -> number % KEYS == key).isSorted());
            });
        });
    }

    @Test
    void separatesTheConsumersOfTwoInstallations() {
        List<Integer> handledByTheOther = new CopyOnWriteArrayList<>();

        installation("insta", recording()).run(first ->
                installation("instb", message -> handledByTheOther.add(message.payload().number())).run(second -> {
                    await().atMost(LIMIT).until(() -> KafkaTestServer.exists(admin, "insta." + deadLetterTopic)
                            && KafkaTestServer.exists(admin, "instb." + deadLetterTopic));
                    KafkaTestServer.send(address, "insta." + topic.name(), "7", body(1));
                    KafkaTestServer.send(address, "instb." + topic.name(), "7", body(2));

                    await().atMost(LIMIT).untilAsserted(() -> {
                        assertThat(handled).containsExactly(1);
                        assertThat(handledByTheOther).containsExactly(2);
                    });
                    assertThat(admin.listConsumerGroups().all().get())
                            .extracting(group -> group.groupId())
                            .contains("insta." + KafkaTestServer.SERVICE, "instb." + KafkaTestServer.SERVICE);
                }));
    }

    @Test
    void keepsTheMessageAndTellsTheReasonInTheDeadLetters() throws Exception {
        createTopic(3, Map.of());
        byte[] largest = new byte[KAFKA_DEFAULT_MESSAGE_LIMIT - RECORD_OVERHEAD];
        new Random(1).nextBytes(largest);
        byte[] compressed = new byte[COMPRESSED_MESSAGE_BYTES];
        Arrays.fill(compressed, (byte) 'x');
        byte[] refused = body(1);

        consuming(message -> {
            throw new RejectedMessageException("não aceito");
        }).run(context -> {
            KafkaTestServer.send(address, topic.name(), "7", refused);
            KafkaTestServer.send(address, topic.name(), "7", largest);
            KafkaTestServer.send(address, topic.name(), "7", compressed);
            KafkaTestServer.send(address, topic.name(), "7", null);

            await().atMost(LIMIT).until(() -> confirmed() == 4);
        });

        List<ConsumerRecord<String, String>> original = KafkaTestServer.readAll(address, topic.name());
        List<ConsumerRecord<String, String>> dead = KafkaTestServer.readAll(address, deadLetterTopic);
        assertThat(dead).extracting(ConsumerRecord::value).containsExactly(
                new String(refused, StandardCharsets.UTF_8), new String(largest, StandardCharsets.UTF_8),
                new String(compressed, StandardCharsets.UTF_8), null
        );
        assertThat(dead).extracting(ConsumerRecord::key).containsOnly("7");
        assertThat(header(dead.getFirst(), KafkaDeadLetters.REASON_HEADER)).contains("não aceito");
        assertThat(header(dead.getFirst(), KafkaDeadLetters.SOURCE_HEADER))
                .isEqualTo(original.getFirst().partition() + ":" + original.getFirst().offset());
        assertThat(header(dead.getFirst(), KafkaDeadLetters.TIME_HEADER)).isNotBlank();
    }

    @Test
    void gathersTheFailuresOfAllPartitionsInTheOrderOfEachKey() throws Exception {
        createTopic(PARTITIONS, Map.of());
        for (int number = 0; number < MESSAGES; number++) {
            publish(keyOfPartition(number % PARTITIONS), number);
        }

        consuming(message -> {
            throw new RejectedMessageException("refused");
        }).withPropertyValues(CONCURRENCY_PROPERTY + PARTITIONS).run(context ->
                await().atMost(LIMIT).until(() -> confirmed() == MESSAGES));

        List<ConsumerRecord<String, String>> original = KafkaTestServer.readAll(address, topic.name());
        List<ConsumerRecord<String, String>> dead = KafkaTestServer.readAll(address, deadLetterTopic);
        assertThat(original).extracting(ConsumerRecord::partition).contains(0, 1, 2);
        assertThat(dead).hasSize(MESSAGES).extracting(ConsumerRecord::partition).containsOnly(0);
        for (int partition = 0; partition < PARTITIONS; partition++) {
            String key = keyOfPartition(partition);
            assertThat(dead).filteredOn(message -> message.key().equals(key))
                    .extracting(message -> header(message, KafkaDeadLetters.SOURCE_HEADER))
                    .containsExactlyElementsOf(original.stream()
                            .filter(message -> message.key().equals(key))
                            .map(message -> message.partition() + ":" + message.offset())
                            .toList());
        }
    }

    @Test
    void leavesTheMessagesToAnotherInstanceWhenTheConsumptionIsOff(CapturedOutput output) {
        List<Integer> handledByTheOther = new CopyOnWriteArrayList<>();

        consuming(recording())
                .withBean(TopicDeclaration.class, () -> TopicDeclaration.of(topic))
                .withPropertyValues("minerva.messaging.consumer.enabled=false")
                .run(off -> {
                    await().atMost(LIMIT).until(() -> KafkaTestServer.exists(admin, topic.name()));
                    off.getBean(MessagingAvailability.class).requireAvailable(topic);
                    off.getBean(MessagePublisher.class).publish(topic, message(1));

                    await().during(OBSERVATION).atMost(LIMIT).until(() -> handled.isEmpty() && confirmed() == 0
                            && !KafkaTestServer.exists(admin, deadLetterTopic));
                    assertThat(output).contains("The consumption is turned off");

                    consuming(message -> handledByTheOther.add(message.payload().number())).run(on -> {
                        await().atMost(LIMIT).until(() -> confirmed() == 1);
                        assertThat(readers()).isEqualTo(1);
                    });
                });

        assertThat(handledByTheOther).containsExactly(1);
        assertThat(handled).isEmpty();
    }

    @Test
    void handlesMessagesOfDifferentPartitionsAtTheSameTime() throws Exception {
        CyclicBarrier together = new CyclicBarrier(PARTITIONS);
        createTopic(PARTITIONS, Map.of());

        consuming(message -> {
            together.await(LIMIT.toSeconds(), TimeUnit.SECONDS);
            handled.add(message.payload().number());
        }).withPropertyValues(CONCURRENCY_PROPERTY + PARTITIONS).run(context -> {
            await().atMost(LIMIT).until(() -> readers() == PARTITIONS);
            for (int partition = 0; partition < PARTITIONS; partition++) {
                publish(keyOfPartition(partition), partition);
            }

            await().atMost(LIMIT).until(() -> confirmed() == PARTITIONS);
            assertThat(handled).containsExactlyInAnyOrder(0, 1, 2);
        });
    }

    @Test
    void keepsTheOrderOfEachKeyWithSimultaneousMessagesAndAFailure() throws Exception {
        List<Integer> attempts = new CopyOnWriteArrayList<>();
        createTopic(PARTITIONS, Map.of());
        for (int number = 0; number < MESSAGES; number++) {
            publish("key-" + number % KEYS, number);
        }

        consumer(MessageConsumer.of(topic).on(KafkaTestServer.eventType(topic, VERB), Changed.class, message -> {
            int number = message.payload().number();
            attempts.add(number);
            if (number == FAILING && attempts.stream().filter(attempt -> attempt == FAILING).count() < 3) {
                throw new IllegalStateException("temporary");
            }
        }).retry(RETRY_DELAY, RETRY_DELAY)).withPropertyValues(CONCURRENCY_PROPERTY + PARTITIONS).run(context ->
                await().atMost(LIMIT).until(() -> confirmed() == MESSAGES));

        for (int key = 0; key < KEYS; key++) {
            int current = key;
            assertThat(attempts).filteredOn(number -> number % KEYS == current).containsExactlyElementsOf(
                    IntStream.range(0, MESSAGES)
                            .filter(number -> number % KEYS == current)
                            .flatMap(number -> IntStream.generate(() -> number).limit(number == FAILING ? 3 : 1))
                            .boxed()
                            .toList());
        }
    }

    @Test
    void stopsAllTheReadersWithinASingleLimit() throws Exception {
        CountDownLatch started = new CountDownLatch(PARTITIONS);
        AtomicLong stopping = new AtomicLong();
        createTopic(PARTITIONS, Map.of());

        consuming(message -> {
            started.countDown();
            new CountDownLatch(1).await();
        }).withPropertyValues(CONCURRENCY_PROPERTY + PARTITIONS)
                .withUserConfiguration(ShortStopConfiguration.class)
                .run(context -> {
                    await().atMost(LIMIT).until(() -> readers() == PARTITIONS);
                    for (int partition = 0; partition < PARTITIONS; partition++) {
                        publish(keyOfPartition(partition), partition);
                    }
                    started.await();
                    stopping.set(System.nanoTime());
                });

        assertThat(Duration.ofNanos(System.nanoTime() - stopping.get()))
                .isBetween(SHORT_STOP, SHORT_STOP.multipliedBy(2));
        assertThat(confirmed()).isZero();
    }

    @Test
    void leavesTheReadersBeyondThePartitionsIdle() throws Exception {
        createTopic(1, Map.of());
        publish("7", 1);
        publish("7", 2);

        consuming(recording()).withPropertyValues(CONCURRENCY_PROPERTY + PARTITIONS).run(context -> {
            await().atMost(LIMIT).until(() -> confirmed() == 2);
            assertThat(handled).containsExactly(1, 2);
        });
    }

    private long readers() throws Exception {
        return admin.describeConsumerGroups(List.of(KafkaTestServer.SERVICE)).all().get()
                .get(KafkaTestServer.SERVICE).members().stream()
                .filter(member -> member.assignment().topicPartitions().stream()
                        .anyMatch(partition -> partition.topic().equals(topic.name())))
                .count();
    }

    private static String keyOfPartition(int partition) {
        return IntStream.iterate(0, number -> number + 1)
                .mapToObj(number -> "key-" + number)
                .filter(key -> BuiltInPartitioner.partitionForKey(
                        key.getBytes(StandardCharsets.UTF_8), PARTITIONS) == partition)
                .findFirst()
                .orElseThrow();
    }

    private ApplicationContextRunner consuming(MessageHandler<Changed> handler) {
        return consumer(MessageConsumer.of(topic).on(KafkaTestServer.eventType(topic, VERB), Changed.class, handler));
    }

    private ApplicationContextRunner consumer(MessageConsumer consumer) {
        return KafkaTestServer.contextRunner().withBean(MessageConsumer.class, () -> consumer);
    }

    private ApplicationContextRunner installation(String prefix, MessageHandler<Changed> handler) {
        return consuming(handler)
                .withPropertyValues(PREFIX_PROPERTY + prefix)
                .withBean(TopicDeclaration.class, () -> TopicDeclaration.of(topic));
    }

    private MessageHandler<Changed> recording() {
        return message -> handled.add(message.payload().number());
    }

    private static MessageHandler<Changed> slowly(List<Integer> numbers, List<Integer> all) {
        return message -> {
            Thread.sleep(Duration.ofMillis(150));
            numbers.add(message.payload().number());
            all.add(message.payload().number());
        };
    }

    private void createTopic(int partitions, Map<String, String> configs) throws Exception {
        admin.createTopics(List.of(new NewTopic(topic.name(), partitions, ONE_REPLICA).configs(configs))).all().get();
        await().atMost(LIMIT).until(() -> KafkaTestServer.exists(admin, topic.name()));
    }

    private void publish(String key, int number) throws Exception {
        KafkaTestServer.send(address, topic.name(), key, body(number));
    }

    private byte[] body(int number) {
        return serializer.serialize(topic, message(number));
    }

    private Message message(int number) {
        return Message.of(KafkaTestServer.eventType(topic, VERB), "7", Map.of("number", number));
    }

    private long confirmed() throws Exception {
        return admin.listConsumerGroupOffsets(KafkaTestServer.SERVICE).partitionsToOffsetAndMetadata().get()
                .entrySet().stream()
                .filter(offset -> offset.getKey().topic().equals(topic.name()))
                .map(Map.Entry::getValue)
                .mapToLong(OffsetAndMetadata::offset)
                .sum();
    }

    private void assertRetention(String name, Duration expected) throws Exception {
        assertThat(KafkaTestServer.config(admin, name).get(TopicConfig.RETENTION_MS_CONFIG).value())
                .isEqualTo(Long.toString(expected.toMillis()));
    }

    private static String header(ConsumerRecord<String, String> message, String name) {
        return new String(message.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    record Changed(Integer number) {
    }

    @Configuration(proxyBeanMethods = false)
    static class ShortStopConfiguration {

        @Bean
        KafkaMessageConsumers kafkaMessageConsumers(
                KafkaConnection connection,
                ConsumerFactory<?, ?> consumerFactory,
                ProducerFactory<?, ?> producerFactory,
                TopicNames topicNames,
                TopicDeclarations declarations,
                MessageConsumers consumers,
                MessageProcessor processor,
                MessagingProperties properties
        ) {
            return new KafkaMessageConsumers(
                    connection,
                    consumerFactory.getConfigurationProperties(),
                    producerFactory.getConfigurationProperties(),
                    topicNames,
                    declarations,
                    consumers,
                    processor,
                    properties.consumer(),
                    SHORT_STOP
            );
        }
    }
}
