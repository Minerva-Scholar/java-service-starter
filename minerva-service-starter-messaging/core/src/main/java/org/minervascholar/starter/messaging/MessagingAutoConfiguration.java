package org.minervascholar.starter.messaging;

import jakarta.validation.Validator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.minervascholar.starter.messaging.MessagingProperties.TopicSecretKeys;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

@AutoConfiguration(after = ValidationAutoConfiguration.class)
@EnableConfigurationProperties(MessagingProperties.class)
public class MessagingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public PayloadProtection payloadProtection(MessagingProperties properties, Environment environment) {
        Map<String, TopicSecretKeys> secretKeys = new HashMap<>(properties.secretKeys());
        configuredTopics(environment).forEach(topic -> secretKeys.putIfAbsent(topic, new TopicSecretKeys("", List.of())));
        return new PayloadProtection(secretKeys);
    }

    // Sem os colchetes no nome do tópico, o Spring descarta a configuração em silêncio, e o conteúdo poderia sair aberto.
    private static Set<String> configuredTopics(Environment environment) {
        return Binder.get(environment)
                .bind("minerva.messaging.secret-keys", Bindable.mapOf(String.class, Object.class))
                .map(Map::keySet)
                .orElse(Set.of());
    }

    @Bean
    @ConditionalOnMissingBean
    public EnvelopeSerializer envelopeSerializer(
            @Value("${spring.application.name}") String service,
            PayloadProtection payloadProtection
    ) {
        return new EnvelopeSerializer(service, payloadProtection);
    }

    @Bean
    @ConditionalOnMissingBean
    public TopicNames topicNames(MessagingProperties properties, @Value("${spring.application.name}") String service) {
        return new TopicNames(properties.topicPrefix(), service);
    }

    @Bean
    @ConditionalOnMissingBean
    public TopicDeclarations topicDeclarations(
            ObjectProvider<TopicDeclaration> declarations,
            PayloadProtection payloadProtection
    ) {
        TopicDeclarations topicDeclarations = new TopicDeclarations(declarations.stream().toList());
        topicDeclarations.all().forEach(declaration -> payloadProtection.requireConsistent(declaration.topic()));
        return topicDeclarations;
    }

    @Bean
    @ConditionalOnMissingBean
    public MessagePublisher messagePublisher(EnvelopeSerializer envelopeSerializer, MessageTransport transport) {
        return new DirectMessagePublisher(envelopeSerializer, transport);
    }

    @Bean
    @ConditionalOnMissingBean
    public MessageConsumers messageConsumers(
            ObjectProvider<MessageConsumer> consumers,
            PayloadProtection payloadProtection
    ) {
        MessageConsumers messageConsumers = new MessageConsumers(consumers.stream().toList());
        messageConsumers.all().forEach(consumer -> payloadProtection.requireConsistent(consumer.topic()));
        return messageConsumers;
    }

    @Bean
    @ConditionalOnMissingBean
    public MessageProcessor messageProcessor(
            PayloadProtection payloadProtection,
            Validator validator,
            ObjectProvider<ProcessedMessages> processedMessages
    ) {
        return processedMessages.stream().findFirst()
                .map(processed -> new MessageProcessor(payloadProtection, validator, processed))
                .orElseGet(() -> new MessageProcessor(payloadProtection, validator));
    }
}
