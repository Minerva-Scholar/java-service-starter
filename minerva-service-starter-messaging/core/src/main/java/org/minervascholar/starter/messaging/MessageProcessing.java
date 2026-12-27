package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.List;
import org.minervascholar.starter.messaging.MessageConsumer.Handling;
import org.minervascholar.starter.messaging.ProcessingResult.Completed;
import org.minervascholar.starter.messaging.ProcessingResult.DeadLetter;
import org.minervascholar.starter.messaging.ProcessingResult.RetryAfter;
import org.minervascholar.starter.web.RequestIdFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import tools.jackson.databind.JsonNode;

public final class MessageProcessing {

    private static final Logger log = LoggerFactory.getLogger(MessageProcessing.class);
    private static final String UNKNOWN_ID = "unknown";
    private static final int MAX_REASON_LENGTH = 500;

    private final EnvelopeReader envelopeReader;
    private final ProcessedMessages processedMessages;
    private final MessageConsumer consumer;
    private final MessageTopic topic;
    private final String key;
    private final byte[] body;
    private String eventId = UNKNOWN_ID;
    private int failures;
    private boolean postponed;

    MessageProcessing(
            EnvelopeReader envelopeReader,
            ProcessedMessages processedMessages,
            MessageConsumer consumer,
            String key,
            byte[] body
    ) {
        this.envelopeReader = envelopeReader;
        this.processedMessages = processedMessages;
        this.consumer = consumer;
        this.topic = consumer.topic();
        this.key = key;
        this.body = body;
    }

    public ProcessingResult attempt() {
        try {
            JsonNode envelope = envelopeReader.parse(body);
            identify(envelope);
            String eventType = envelopeReader.text(envelope, "eventType");
            Handling<?> handling = consumer.handling(eventType);
            if (handling == null && topic.kind() == MessageTopic.Kind.EVENT) {
                return new Completed();
            }
            try (var ignored = MDC.putCloseable(
                    RequestIdFilter.MDC_REQUEST_ID, envelopeReader.text(envelope, "correlationId"))) {
                return handling == null ? unknownCommand(eventType) : handle(handling, envelope);
            }
        } catch (InvalidReceivedMessageException exception) {
            return deadLetter(exception.getMessage(), null);
        } catch (Throwable unexpected) {
            // Sem um resultado, a ferramenta receberia a mesma mensagem para sempre.
            return retryOrGiveUp(unexpected);
        }
    }

    private void identify(JsonNode envelope) {
        try {
            eventId = envelopeReader.eventId(envelope).toString();
        } catch (InvalidReceivedMessageException exception) {
            eventId = UNKNOWN_ID;
        }
    }

    private <T> ProcessingResult handle(Handling<T> handling, JsonNode envelope) {
        ReceivedMessage<T> message;
        try {
            message = envelopeReader.read(topic, envelope, key, handling.payloadType());
        } catch (InvalidReceivedMessageException | UnreadablePayloadException exception) {
            return deadLetter(exception.getMessage(), null);
        }
        try {
            processedMessages.handleOnce(message.eventId(), () -> handling.handler().handle(message));
            return new Completed();
        } catch (RejectedMessageException exception) {
            return deadLetter("Rejected: " + describe(exception), exception);
        } catch (RetryLaterException exception) {
            return postpone(exception);
        } catch (Throwable failure) {
            return retryOrGiveUp(failure);
        }
    }

    private ProcessingResult unknownCommand(String eventType) {
        return deadLetter(topic.accepts(eventType)
                ? "Command '" + eventType + "' is unknown"
                : "The event type does not belong to the topic", null);
    }

    private ProcessingResult postpone(RetryLaterException exception) {
        if (!postponed) {
            postponed = true;
            log.warn("Message '{}' of topic '{}' was postponed and will be tried until it can be handled: {}",
                    eventId, topic, describe(exception));
        }
        return new RetryAfter(exception.delay());
    }

    private ProcessingResult retryOrGiveUp(Throwable failure) {
        List<Duration> delays = consumer.retryDelays();
        failures++;
        if (failures > delays.size()) {
            return deadLetter("Failed " + failures + " times: " + describe(failure), failure);
        }
        Duration delay = delays.get(failures - 1);
        log.warn("Message '{}' of topic '{}' failed on attempt {} of {}. Trying again in {} ms: {}",
                eventId, topic, failures, delays.size() + 1, delay.toMillis(), describe(failure));
        return new RetryAfter(delay);
    }

    private ProcessingResult deadLetter(String reason, Throwable failure) {
        String summary = reason.length() > MAX_REASON_LENGTH ? reason.substring(0, MAX_REASON_LENGTH) : reason;
        log.error("Message '{}' of topic '{}' goes to the dead letter topic. {}",
                eventId, topic, summary, topic.isProtected() ? null : failure);
        return new DeadLetter(summary);
    }

    // A mensagem de uma exceção pode citar o conteúdo, que em um tópico protegido não vai para o log nem para a DLT.
    private String describe(Throwable failure) {
        String type = failure.getClass().getName();
        return topic.isProtected() || failure.getMessage() == null ? type : type + ": " + failure.getMessage();
    }
}
