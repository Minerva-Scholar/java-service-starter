package org.minervascholar.starter.messaging;

import java.time.Duration;

public sealed interface ProcessingResult {

    record Completed() implements ProcessingResult {
    }

    record RetryAfter(Duration delay) implements ProcessingResult {
    }

    record DeadLetter(String reason) implements ProcessingResult {
    }
}
