package org.minervascholar.starter.messaging;

import java.time.Duration;

public class RetryLaterException extends RuntimeException {

    private final Duration delay;

    public RetryLaterException(String message, Duration delay) {
        this(message, delay, null);
    }

    public RetryLaterException(String message, Duration delay, Throwable cause) {
        super(message, cause);
        if (!delay.isPositive()) {
            throw new IllegalArgumentException("The delay must be positive.");
        }
        this.delay = delay;
    }

    public Duration delay() {
        return delay;
    }
}
