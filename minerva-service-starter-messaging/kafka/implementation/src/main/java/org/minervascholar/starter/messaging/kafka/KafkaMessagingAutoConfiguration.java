package org.minervascholar.starter.messaging.kafka;

import org.minervascholar.starter.messaging.MessageConsumers;
import org.minervascholar.starter.messaging.MessageProcessor;
import org.minervascholar.starter.messaging.MessageTransport;
import org.minervascholar.starter.messaging.MessagingAutoConfiguration;
import org.minervascholar.starter.messaging.MessagingAvailability;
import org.minervascholar.starter.messaging.MessagingProperties;
import org.minervascholar.starter.messaging.PayloadProtection;
import org.minervascholar.starter.messaging.TopicDeclarations;
import org.minervascholar.starter.messaging.TopicNames;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.ProducerFactory;

@AutoConfiguration(after = {KafkaAutoConfiguration.class, MessagingAutoConfiguration.class})
public class KafkaMessagingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public KafkaConnection kafkaConnection(
            ProducerFactory<?, ?> producerFactory,
            KafkaAdmin kafkaAdmin,
            MessagingProperties properties
    ) {
        return new KafkaConnection(
                producerFactory.getConfigurationProperties(),
                kafkaAdmin.getConfigurationProperties(),
                properties.publishTimeout()
        );
    }

    @Bean
    @ConditionalOnMissingBean
    public MessageTransport messageTransport(KafkaConnection connection, TopicNames topicNames) {
        return new KafkaMessageTransport(connection, topicNames);
    }

    @Bean
    @ConditionalOnMissingBean
    public MessagingAvailability messagingAvailability(
            KafkaConnection connection,
            TopicNames topicNames,
            PayloadProtection payloadProtection
    ) {
        return new KafkaMessagingAvailability(connection, topicNames, payloadProtection);
    }

    @Bean
    @ConditionalOnMissingBean
    public KafkaTopicInitializer kafkaTopicInitializer(
            KafkaConnection connection,
            TopicNames topicNames,
            TopicDeclarations declarations
    ) {
        return new KafkaTopicInitializer(connection, topicNames, declarations.all());
    }

    @Bean
    @ConditionalOnMissingBean
    public KafkaMessageConsumers kafkaMessageConsumers(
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
                properties.consumer()
        );
    }
}
