package org.minervascholar.starter.messaging.testing;

import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
class MessagingTestConfiguration {

    @Bean
    MessagingTestClient messagingTestClient(
            TopicNames topicNames,
            TopicDeclarations declarations,
            MessageConsumers consumers,
            PayloadProtection payloadProtection
    ) {
        return new MessagingTestClient(
                MessagingTestEnvironment.server().connect(MessagingTestClient.MESSAGE_LIMIT),
                topicNames,
                declarations,
                consumers,
                payloadProtection
        );
    }
}
