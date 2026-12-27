package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

// Quem falhou espera cada vez mais, para que uma falha demorada não tome o tempo dos outros.
final class Backoff<T> {

    private static final Duration FIRST_WAIT = Duration.ofSeconds(1);
    private static final Duration LONGEST_WAIT = Duration.ofSeconds(30);

    private final Map<T, Failure> failures = new ConcurrentHashMap<>();

    boolean failed(T subject) {
        Failure previous = failures.get(subject);
        Duration delay = previous == null ? FIRST_WAIT : previous.delay().multipliedBy(2);
        failures.put(subject, new Failure(
                delay.compareTo(LONGEST_WAIT) > 0 ? LONGEST_WAIT : delay, System.nanoTime()
        ));
        return previous == null;
    }

    boolean recovered(T subject) {
        return failures.remove(subject) != null;
    }

    void clear() {
        failures.clear();
    }

    Set<T> waiting() {
        return failures.entrySet().stream()
                .filter(failure -> System.nanoTime() - failure.getValue().at() < failure.getValue().delay().toNanos())
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    private record Failure(Duration delay, long at) {
    }
}
