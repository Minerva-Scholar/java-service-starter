package org.minervascholar.starter.messaging.testing;

import java.util.List;
import org.minervascholar.starter.messaging.JdbcOutbox;
import org.minervascholar.starter.messaging.JdbcProcessedMessages;
import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.MessagingProperties;
import org.minervascholar.starter.messaging.OutboxPublication;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
class MessagingTestConfiguration {

    @Bean
    MessagingTestClient messagingTestClient(
            TopicNames topicNames,
            TopicDeclarations declarations,
            MessageConsumers consumers,
            PayloadProtection payloadProtection,
            MessagingProperties properties,
            ObjectProvider<JdbcOutbox> outbox,
            ObjectProvider<OutboxPublication> publication,
            ObjectProvider<JdbcProcessedMessages> processedMessages
    ) {
        return new MessagingTestClient(
                MessagingTestEnvironment.server().connect(MessagingTestClient.MESSAGE_LIMIT),
                topicNames,
                declarations,
                properties.consumer().enabled() ? consumers : new MessageConsumers(List.of()),
                payloadProtection,
                new DatabaseMessages(
                        outbox.stream().findFirst(),
                        publication.stream().findFirst(),
                        processedMessages.stream().findFirst()
                )
        );
    }
}
