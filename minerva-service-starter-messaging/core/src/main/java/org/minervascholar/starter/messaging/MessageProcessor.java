package org.minervascholar.starter.messaging;

import jakarta.validation.Validator;

public class MessageProcessor {

    private final EnvelopeReader envelopeReader;
    private final ProcessedMessages processedMessages;

    public MessageProcessor(PayloadProtection payloadProtection, Validator validator) {
        this(payloadProtection, validator, (eventId, handling) -> handling.run());
    }

    public MessageProcessor(PayloadProtection payloadProtection, Validator validator, ProcessedMessages processedMessages) {
        this.envelopeReader = new EnvelopeReader(payloadProtection, validator);
        this.processedMessages = processedMessages;
    }

    public MessageProcessing start(MessageConsumer consumer, String key, byte[] body) {
        return new MessageProcessing(envelopeReader, processedMessages, consumer, key, body);
    }
}
