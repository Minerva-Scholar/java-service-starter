package org.minervascholar.starter.messaging.testing;

import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.awaitility.core.ConditionTimeoutException;
import org.minervascholar.starter.messaging.EnvelopeSerializer;
import org.minervascholar.starter.messaging.Message;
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
    private final Duration preparationLimit;
    private final Duration messageLimit;
    private final PayloadProtection payloadProtection;
    private final EnvelopeSerializer envelopeSerializer;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final Set<String> topics = new HashSet<>();

    MessagingTestClient(
            MessagingTestConnection connection,
            TopicNames topicNames,
            TopicDeclarations declarations,
            PayloadProtection payloadProtection
    ) {
        this(connection, topicNames, declarations, payloadProtection, PREPARATION_LIMIT, MESSAGE_LIMIT);
    }

    MessagingTestClient(
            MessagingTestConnection connection,
            TopicNames topicNames,
            TopicDeclarations declarations,
            PayloadProtection payloadProtection,
            Duration preparationLimit,
            Duration messageLimit
    ) {
        this.connection = connection;
        this.topicNames = topicNames;
        this.declarations = declarations;
        this.payloadProtection = payloadProtection;
        this.envelopeSerializer = new EnvelopeSerializer(PRODUCER, payloadProtection);
        this.preparationLimit = preparationLimit;
        this.messageLimit = messageLimit;
        declarations.all().forEach(declaration -> topics.add(topicNames.onServer(declaration.topic())));
    }

    public void createTopic(MessageTopic topic) {
        if (!connection.isReady(topicNames.onServer(topic))) {
            connection.createTopic(topicNames.onServer(topic));
            awaitReady(topic);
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
        List<PublishedMessage> found = new ArrayList<>();
        try {
            await().pollInSameThread().atMost(messageLimit).pollInterval(POLL).until(() -> {
                found.clear();
                found.addAll(messages(topic));
                return found.size() >= count;
            });
            return List.copyOf(found);
        } catch (ConditionTimeoutException timeout) {
            throw new AssertionError("Expected " + count + " messages in topic '" + topic + "' within "
                    + messageLimit.toMillis() + " ms, but found " + found.size() + ": "
                    + found.stream().map(PublishedMessage::eventType).toList(), timeout);
        }
    }

    public List<PublishedMessage> messages(MessageTopic topic) {
        return connection.messagesOfTheTest(topicNames.onServer(topic)).stream()
                .map(message -> published(topic, message))
                .toList();
    }

    void startTest() {
        declarations.all().forEach(declaration -> awaitReady(declaration.topic()));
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

    private void awaitReady(MessageTopic topic) {
        try {
            await().pollInSameThread().atMost(preparationLimit).pollInterval(POLL)
                    .until(() -> connection.isReady(topicNames.onServer(topic)));
        } catch (ConditionTimeoutException timeout) {
            throw new AssertionError("Topic '" + topic + "' was not ready within " + preparationLimit.toMillis()
                    + " ms. The log of the service shows why it could not be created.", timeout);
        }
    }
}
