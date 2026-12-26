package org.minervascholar.starter.messaging;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.minervascholar.starter.web.RequestIdFilter;
import org.slf4j.MDC;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class EnvelopeSerializer {

    // Limite do contrato, igual em qualquer ferramenta.
    public static final int MAX_MESSAGE_BYTES = 1_000_000;

    private final String producer;
    // Mapper próprio: a configuração do Jackson no serviço não pode mudar o formato das mensagens.
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public EnvelopeSerializer(String producer) {
        this.producer = producer;
    }

    public byte[] serialize(MessageTopic topic, Message message) {
        if (!topic.accepts(message.eventType())) {
            throw new InvalidMessageException(
                    "Event type '" + message.eventType() + "' does not belong to topic '" + topic + "'."
            );
        }
        byte[] body = write(message);
        if (body.length + message.key().getBytes(StandardCharsets.UTF_8).length > MAX_MESSAGE_BYTES) {
            throw new InvalidMessageException(
                    "Message '" + message.eventId() + "' exceeds the limit of " + MAX_MESSAGE_BYTES + " bytes."
            );
        }
        return body;
    }

    private byte[] write(Message message) {
        try {
            JsonNode payload = jsonMapper.valueToTree(message.payload());
            if (!payload.isObject()) {
                throw new InvalidMessageException(
                        "Payload of message '" + message.eventId() + "' must be a JSON object."
                );
            }
            return jsonMapper.writeValueAsBytes(new MessageEnvelope(
                    message.eventId(),
                    message.eventType(),
                    message.occurredAt(),
                    producer,
                    correlationId(),
                    payload
            ));
        } catch (JacksonException exception) {
            throw new InvalidMessageException(
                    "Payload of message '" + message.eventId() + "' could not be written as JSON.", exception
            );
        }
    }

    private static String correlationId() {
        String requestId = MDC.get(RequestIdFilter.MDC_REQUEST_ID);
        return requestId == null || requestId.isBlank() ? UUID.randomUUID().toString() : requestId;
    }
}
