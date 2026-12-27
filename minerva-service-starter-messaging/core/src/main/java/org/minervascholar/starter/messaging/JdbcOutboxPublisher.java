package org.minervascholar.starter.messaging;

import java.util.List;
import javax.sql.DataSource;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class JdbcOutboxPublisher implements OutboxPublisher {

    private final EnvelopeSerializer envelopeSerializer;
    private final JdbcOutbox outbox;
    private final DataSource dataSource;
    private final List<PendingChanges> pendingChanges;

    JdbcOutboxPublisher(
            EnvelopeSerializer envelopeSerializer,
            JdbcOutbox outbox,
            DataSource dataSource,
            List<PendingChanges> pendingChanges
    ) {
        this.envelopeSerializer = envelopeSerializer;
        this.outbox = outbox;
        this.dataSource = dataSource;
        this.pendingChanges = pendingChanges;
    }

    @Override
    public void publish(MessageTopic topic, Message message) {
        requireWritableTransaction(topic);
        byte[] body = envelopeSerializer.serialize(topic, message);
        OutboxTransaction.current().add(new OutboxMessage(message.eventId(), topic.name(), message.key(), body));
    }

    // Fora dos beans: o Spring Boot procura os ouvintes ao criar o gerenciador de transações, de que este depende.
    TransactionExecutionListener transactionListener() {
        return new TransactionExecutionListener() {

            @Override
            public void beforeCommit(TransactionExecution transaction) {
                // Com uma TransactionException, o Spring não desfaz a transação: a mudança ficaria sem a mensagem.
                try {
                    store(transaction);
                } catch (TransactionTimedOutException exception) {
                    throw new QueryTimeoutException("The transaction timed out before its messages were stored.", exception);
                } catch (TransactionException exception) {
                    throw new IllegalStateException("The messages of the transaction could not be stored.", exception);
                }
            }
        };
    }

    // Chamado depois de todos os participantes da transação, que ainda podem mudar o banco ou publicar.
    private void store(TransactionExecution transaction) {
        if (!transaction.isNewTransaction() || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        OutboxTransaction messages = OutboxTransaction.current();
        if (!messages.isEmpty()) {
            // Com as mudanças já enviadas, a transação não espera por uma linha do serviço com as chaves travadas.
            pendingChanges.forEach(PendingChanges::flush);
            outbox.add(messages.close());
        }
        messages.close();
    }

    private void requireWritableTransaction(MessageTopic topic) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.getResource(dataSource) == null) {
            throw new IllegalStateException(
                    "The outbox needs an open transaction in the database of the service: topic '" + topic + "'."
            );
        }
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("The outbox cannot write in a read-only transaction: topic '" + topic + "'.");
        }
    }
}
