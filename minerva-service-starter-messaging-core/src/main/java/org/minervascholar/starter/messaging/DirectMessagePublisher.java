package org.minervascholar.starter.messaging;

import org.springframework.transaction.support.TransactionSynchronizationManager;

public class DirectMessagePublisher implements MessagePublisher {

    private final EnvelopeSerializer envelopeSerializer;
    private final MessageTransport transport;

    public DirectMessagePublisher(EnvelopeSerializer envelopeSerializer, MessageTransport transport) {
        this.envelopeSerializer = envelopeSerializer;
        this.transport = transport;
    }

    @Override
    public void publish(MessageTopic topic, Message message) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException(
                    "A message cannot be published directly inside a database transaction: topic '" + topic + "'."
            );
        }
        transport.send(topic, message.key(), envelopeSerializer.serialize(topic, message));
    }
}
