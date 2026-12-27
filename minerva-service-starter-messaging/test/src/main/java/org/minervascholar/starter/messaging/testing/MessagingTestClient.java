package org.minervascholar.starter.messaging.testing;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionTimeoutException;
import org.minervascholar.starter.messaging.EnvelopeSerializer;
import org.minervascholar.starter.messaging.Message;
import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection.StoredMessage;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

public final class MessagingTestClient implements AutoCloseable {

    public static final String PRODUCER = "test";

    static final Duration MESSAGE_LIMIT = Duration.ofSeconds(10);

    private static final Duration PREPARATION_LIMIT = Duration.ofSeconds(30);
    private static final Duration POLL = Duration.ofMillis(100);

    private final MessagingTestConnection connection;
    private final TopicNames topicNames;
    private final TopicDeclarations declarations;
    private final MessageConsumers consumers;
    private final Duration preparationLimit;
    private final Duration messageLimit;
    private final PayloadProtection payloadProtection;
    private final StoredMessages storedMessages;
    private final EnvelopeSerializer envelopeSerializer;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final Set<String> topics = new HashSet<>();

    MessagingTestClient(
            MessagingTestConnection connection,
            TopicNames topicNames,
            TopicDeclarations declarations,
            MessageConsumers consumers,
            PayloadProtection payloadProtection,
            StoredMessages storedMessages
    ) {
        this(connection, topicNames, declarations, consumers, payloadProtection, storedMessages,
                PREPARATION_LIMIT, MESSAGE_LIMIT);
    }

    MessagingTestClient(
            MessagingTestConnection connection,
            TopicNames topicNames,
            TopicDeclarations declarations,
            MessageConsumers consumers,
            PayloadProtection payloadProtection,
            StoredMessages storedMessages,
            Duration preparationLimit,
            Duration messageLimit
    ) {
        this.connection = connection;
        this.topicNames = topicNames;
        this.declarations = declarations;
        this.consumers = consumers;
        this.payloadProtection = payloadProtection;
        this.storedMessages = storedMessages;
        this.envelopeSerializer = new EnvelopeSerializer(PRODUCER, payloadProtection);
        this.preparationLimit = preparationLimit;
        this.messageLimit = messageLimit;
        declarations.all().forEach(declaration -> topics.add(topicNames.onServer(declaration.topic())));
    }

    public void createTopic(MessageTopic topic) {
        if (!connection.isReady(topicNames.onServer(topic))) {
            connection.createTopic(topicNames.onServer(topic));
            awaitReady(topicNames.onServer(topic));
        }
        topics.add(topicNames.onServer(topic));
    }

    public void publish(MessageTopic topic, Message message) {
        send(topic, message.key(), envelopeSerializer.serialize(topic, message));
    }

    public void publishJson(MessageTopic topic, String key, String envelope) {
        String body = topic.isProtected() ? jsonMapper.writeValueAsString(protect(topic, envelope)) : envelope;
        send(topic, key, body.getBytes(StandardCharsets.UTF_8));
    }

    public List<PublishedMessage> awaitMessages(MessageTopic topic, int count) {
        return await(count, "messages in topic '" + topic + "'", () -> published(topic), PublishedMessage::eventType);
    }

    public List<PublishedMessage> messages(MessageTopic topic) {
        awaitOutbox(topic);
        return published(topic);
    }

    private List<PublishedMessage> published(MessageTopic topic) {
        return connection.messagesOfTheTest(topicNames.onServer(topic)).stream()
                .map(message -> published(topic, message))
                .toList();
    }

    public List<StoredMessage> awaitDeadLetters(MessageTopic topic, int count) {
        return await(count, "dead letters of topic '" + topic + "'", () -> deadLetters(topic), StoredMessage::key);
    }

    public List<StoredMessage> deadLetters(MessageTopic topic) {
        return connection.messagesOfTheTest(topicNames.deadLetterOnServer(topic));
    }

    // O consumidor espera o tópico, que em uma instalação real é criado pelo serviço dono.
    void startTest() {
        storedMessages.clear();
        declarations.all().forEach(declaration -> awaitReady(topicNames.onServer(declaration.topic())));
        consumers.all().forEach(consumer -> createTopic(consumer.topic()));
        consumers.all().forEach(consumer -> {
            String deadLetterTopic = topicNames.deadLetterOnServer(consumer.topic());
            awaitReady(deadLetterTopic);
            topics.add(deadLetterTopic);
        });
        connection.startTest(Set.copyOf(topics));
    }

    @Override
    public void close() {
        connection.close();
    }

    private void send(MessageTopic topic, String key, byte[] body) {
        createTopic(topic);
        connection.send(topicNames.onServer(topic), key, body);
    }

    private JsonNode protect(MessageTopic topic, String json) {
        ObjectNode envelope = (ObjectNode) jsonMapper.readTree(json);
        return envelope.set("payload", payloadProtection.protect(
                topic, envelope.path("eventId").asString(), envelope.path("eventType").asString(), envelope.path("payload")
        ));
    }

    private PublishedMessage published(MessageTopic topic, StoredMessage message) {
        try {
            PublishedMessage published = new PublishedMessage(message.key(), jsonMapper.readTree(message.body()));
            if (topic.isProtected()) {
                ((ObjectNode) published.envelope()).set("payload", payloadProtection.reveal(
                        topic, published.eventId(), published.eventType(), published.payload()
                ));
            }
            return published;
        } catch (JacksonException exception) {
            throw new AssertionError(
                    "Message with key '" + message.key() + "' in topic '" + topic + "' is not valid JSON.", exception
            );
        }
    }

    private <T> List<T> await(int count, String expected, Supplier<List<T>> reading, Function<T, String> description) {
        List<T> found = new ArrayList<>();
        try {
            Awaitility.await().pollInSameThread().atMost(messageLimit).pollInterval(POLL).until(() -> {
                found.clear();
                found.addAll(reading.get());
                return found.size() >= count;
            });
            return List.copyOf(found);
        } catch (ConditionTimeoutException timeout) {
            throw new AssertionError("Expected " + count + " " + expected + " within " + messageLimit.toMillis()
                    + " ms, but found " + found.size() + ": " + found.stream().map(description).toList(), timeout);
        }
    }

    private void awaitOutbox(MessageTopic topic) {
        try {
            Awaitility.await().pollInSameThread().atMost(messageLimit).pollInterval(POLL).pollDelay(Duration.ZERO)
                    .until(() -> !storedMessages.hasPending(topic));
        } catch (ConditionTimeoutException timeout) {
            throw new AssertionError("The outbox still has messages for topic '" + topic + "' after "
                    + messageLimit.toMillis() + " ms. The log of the service shows why. If another service owns the topic, create it with createTopic.", timeout);
        }
    }

    private void awaitReady(String topicOnServer) {
        try {
            Awaitility.await().pollInSameThread().atMost(preparationLimit).pollInterval(POLL)
                    .until(() -> connection.isReady(topicOnServer));
        } catch (ConditionTimeoutException timeout) {
            throw new AssertionError("Topic '" + topicOnServer + "' was not ready within " + preparationLimit.toMillis()
                    + " ms. The log of the service shows why it could not be created.", timeout);
        }
    }
}
