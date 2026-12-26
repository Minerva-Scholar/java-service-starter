package org.minervascholar.starter.messaging;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(MessagingProperties.class)
public class MessagingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public EnvelopeSerializer envelopeSerializer(@Value("${spring.application.name}") String service) {
        return new EnvelopeSerializer(service);
    }

    @Bean
    @ConditionalOnMissingBean
    public TopicNames topicNames(MessagingProperties properties) {
        return new TopicNames(properties.topicPrefix());
    }

    @Bean
    @ConditionalOnMissingBean
    public TopicDeclarations topicDeclarations(ObjectProvider<TopicDeclaration> declarations) {
        return new TopicDeclarations(declarations.stream().toList());
    }

    @Bean
    @ConditionalOnMissingBean
    public MessagePublisher messagePublisher(EnvelopeSerializer envelopeSerializer, MessageTransport transport) {
        return new DirectMessagePublisher(envelopeSerializer, transport);
    }
}
