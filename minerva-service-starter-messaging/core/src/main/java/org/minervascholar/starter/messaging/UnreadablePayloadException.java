package org.minervascholar.starter.messaging;

public class UnreadablePayloadException extends RuntimeException {

    public UnreadablePayloadException(String message) {
        super(message);
    }
}
