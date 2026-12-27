package org.minervascholar.starter.messaging.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.messaging.MessageConsumer;
import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.MessageTopic;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.TopicDeclaration;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.minervascholar.starter.messaging.testing.MessagingTestConnection.StoredMessage;
import org.mockito.InOrder;

class MessagingTestClientTest {

    private static final MessageTopic TOPIC = MessageTopic.events("people.affiliation.v1");
    private static final String PREFIX = "test-1";
    private static final String SERVICE = "auth";
    private static final String TOPIC_ON_SERVER = PREFIX + "." + TOPIC.name();
    private static final MessageTopic OTHER_SERVICE_TOPIC = MessageTopic.commands("notification.email.v1");
    private static final String OTHER_TOPIC_ON_SERVER = PREFIX + "." + OTHER_SERVICE_TOPIC.name();
    private static final Duration LONG_LIMIT = Duration.ofSeconds(10);
    private static final Duration SHORT_LIMIT = Duration.ofMillis(300);
    private static final String KEY = "7";
    private static final String INVALID_JSON = "not json";

    private final MessagingTestConnection connection = mock(MessagingTestConnection.class);
    private final StoredMessages storedMessages = mock(StoredMessages.class);

    @Test
    void waitsForTheDeclaredTopicsBeforeTheTest() {
        when(connection.isReady(TOPIC_ON_SERVER)).thenReturn(false, false, true);

        client(LONG_LIMIT).startTest();

        InOrder order = inOrder(connection);
        order.verify(connection, times(3)).isReady(TOPIC_ON_SERVER);
        order.verify(connection).startTest(Set.of(TOPIC_ON_SERVER));
    }

    @Test
    void startsTheNextTestAlsoWithTheTopicsOfOtherServices() {
        when(connection.isReady(anyString())).thenReturn(true);
        MessagingTestClient client = client(LONG_LIMIT);

        client.createTopic(OTHER_SERVICE_TOPIC);
        client.startTest();

        verify(connection).startTest(Set.of(TOPIC_ON_SERVER, OTHER_TOPIC_ON_SERVER));
    }

    @Test
    void preparesTheConsumedTopicsAndTheirDeadLetters() {
        MessageConsumer consumer = MessageConsumer.of(OTHER_SERVICE_TOPIC)
                .on("notification.email.send", Map.class, message -> { });
        String deadLetters = OTHER_TOPIC_ON_SERVER + "." + SERVICE + ".dlt";
        when(connection.isReady(TOPIC_ON_SERVER)).thenReturn(true);
        when(connection.isReady(OTHER_TOPIC_ON_SERVER)).thenReturn(false, true);
        when(connection.isReady(deadLetters)).thenReturn(false, true);

        client(LONG_LIMIT, consumer).startTest();

        verify(connection).createTopic(OTHER_TOPIC_ON_SERVER);
        verify(connection).startTest(Set.of(TOPIC_ON_SERVER, OTHER_TOPIC_ON_SERVER, deadLetters));
    }

    @Test
    void namesTheTopicThatIsNotReady() {
        assertThatExceptionOfType(AssertionError.class)
                .isThrownBy(client(SHORT_LIMIT)::startTest)
                .withMessageContaining(TOPIC.name());
    }

    @Test
    void leavesATopicThatCouldNotBeCreatedOutOfTheNextTest() {
        when(connection.isReady(TOPIC_ON_SERVER)).thenReturn(true);
        doThrow(IllegalStateException.class).when(connection).createTopic(OTHER_TOPIC_ON_SERVER);
        MessagingTestClient client = client(LONG_LIMIT);

        assertThatIllegalStateException().isThrownBy(() -> client.createTopic(OTHER_SERVICE_TOPIC));
        client.startTest();

        verify(connection).startTest(Set.of(TOPIC_ON_SERVER));
    }

    @Test
    void readsOnlyAfterTheOutboxPublishedEverything() {
        when(storedMessages.hasPending(TOPIC)).thenReturn(true, true, false);

        client(LONG_LIMIT).messages(TOPIC);

        InOrder order = inOrder(storedMessages, connection);
        order.verify(storedMessages, times(3)).hasPending(TOPIC);
        order.verify(connection).messagesOfTheTest(TOPIC_ON_SERVER);
    }

    @Test
    void explainsThatTheOutboxCouldNotPublish() {
        when(storedMessages.hasPending(TOPIC)).thenReturn(true);

        assertThatExceptionOfType(AssertionError.class)
                .isThrownBy(() -> client(SHORT_LIMIT).messages(TOPIC))
                .withMessageContaining(TOPIC.name())
                .withMessageContaining("createTopic");
    }

    @Test
    void discardsWhatTheLastTestLeftInTheDatabaseBeforeTheNextOne() {
        when(connection.isReady(anyString())).thenReturn(true);

        client(LONG_LIMIT).startTest();

        InOrder order = inOrder(storedMessages, connection);
        order.verify(storedMessages).clear();
        order.verify(connection).startTest(any());
    }

    @Test
    void createsAMissingTopicBeforePublishing() {
        when(connection.isReady(TOPIC_ON_SERVER)).thenReturn(false, true);

        client(LONG_LIMIT).publishJson(TOPIC, KEY, "{}");

        InOrder order = inOrder(connection);
        order.verify(connection).createTopic(TOPIC_ON_SERVER);
        order.verify(connection).send(eq(TOPIC_ON_SERVER), eq(KEY), any());
    }

    @Test
    void namesTheTopicOfAMessageThatIsNotJson() {
        when(connection.messagesOfTheTest(anyString())).thenReturn(List.of(new StoredMessage(KEY, INVALID_JSON)));

        assertThatExceptionOfType(AssertionError.class)
                .isThrownBy(() -> client(LONG_LIMIT).messages(TOPIC))
                .withMessageContaining(TOPIC.name())
                .withMessageContaining(KEY);
    }

    @Test
    void needsExactlyOneTool() {
        MessagingTestServer server = mock(MessagingTestServer.class);

        assertThat(MessagingTestEnvironment.single(List.of(server))).isSameAs(server);
        for (List<MessagingTestServer> servers : List.of(List.<MessagingTestServer>of(), List.of(server, server))) {
            assertThatIllegalStateException().isThrownBy(() -> MessagingTestEnvironment.single(servers));
        }
    }

    private MessagingTestClient client(Duration limit, MessageConsumer... consumers) {
        return new MessagingTestClient(
                connection,
                new TopicNames(PREFIX, SERVICE),
                new TopicDeclarations(List.of(TopicDeclaration.of(TOPIC))),
                new MessageConsumers(List.of(consumers)),
                new PayloadProtection(Map.of()),
                storedMessages,
                limit,
                limit
        );
    }
}
