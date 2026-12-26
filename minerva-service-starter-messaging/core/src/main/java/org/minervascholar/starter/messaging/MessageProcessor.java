package org.minervascholar.starter.messaging;

import jakarta.validation.Validator;

public class MessageProcessor {

    private final EnvelopeReader envelopeReader;

    public MessageProcessor(PayloadProtection payloadProtection, Validator validator) {
        this.envelopeReader = new EnvelopeReader(payloadProtection, validator);
    }

    public MessageProcessing start(MessageConsumer consumer, String key, byte[] body) {
        return new MessageProcessing(envelopeReader, consumer, key, body);
    }
}
