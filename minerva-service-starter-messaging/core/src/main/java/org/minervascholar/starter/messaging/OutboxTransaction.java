package org.minervascholar.starter.messaging;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// As mensagens de uma transação, que só são gravadas no fim dela.
final class OutboxTransaction implements TransactionSynchronization {

    private final List<OutboxMessage> messages = new ArrayList<>();
    private final Map<Object, Integer> savepoints = new IdentityHashMap<>();
    private boolean closed;

    static OutboxTransaction current() {
        return TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(OutboxTransaction.class::isInstance)
                .map(OutboxTransaction.class::cast)
                .findFirst()
                .orElseGet(OutboxTransaction::register);
    }

    private static OutboxTransaction register() {
        OutboxTransaction transaction = new OutboxTransaction();
        TransactionSynchronizationManager.registerSynchronization(transaction);
        return transaction;
    }

    void add(OutboxMessage message) {
        if (closed) {
            throw new IllegalStateException(
                    "The transaction is already being committed, and message '" + message.eventId() + "' would be lost."
            );
        }
        messages.add(message);
    }

    boolean isEmpty() {
        return messages.isEmpty();
    }

    List<OutboxMessage> close() {
        closed = true;
        return messages;
    }

    @Override
    public void savepoint(Object savepoint) {
        savepoints.put(savepoint, messages.size());
    }

    @Override
    public void savepointRollback(Object savepoint) {
        messages.subList(savepoints.getOrDefault(savepoint, 0), messages.size()).clear();
    }
}
