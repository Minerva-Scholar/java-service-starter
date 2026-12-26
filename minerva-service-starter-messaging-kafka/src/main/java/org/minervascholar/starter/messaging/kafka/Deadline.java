package org.minervascholar.starter.messaging.kafka;

import java.time.Duration;

final class Deadline {

    private final long expiresAt;

    private Deadline(long expiresAt) {
        this.expiresAt = expiresAt;
    }

    static Deadline after(Duration duration) {
        return new Deadline(System.nanoTime() + duration.toNanos());
    }

    Duration remaining() {
        return Duration.ofNanos(Math.max(0, expiresAt - System.nanoTime()));
    }

    int remainingMillis() {
        return Math.toIntExact(remaining().toMillis());
    }
}
