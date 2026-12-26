package org.minervascholar.starter.messaging;

public class RejectedMessageException extends RuntimeException {

    public RejectedMessageException(String message) {
        super(message);
    }

    public RejectedMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
