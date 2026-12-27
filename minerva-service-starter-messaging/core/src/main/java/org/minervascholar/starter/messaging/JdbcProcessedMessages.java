package org.minervascholar.starter.messaging;

import java.time.Duration;
import java.util.UUID;
import javax.sql.DataSource;
import org.minervascholar.starter.messaging.MessagingTables.Table;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

public class JdbcProcessedMessages implements ProcessedMessages {

    private static final Logger log = LoggerFactory.getLogger(JdbcProcessedMessages.class);
    private static final Duration WAIT_FOR_THE_OTHER_HANDLING = Duration.ofSeconds(1);
    private static final int CLEANING_BATCH = 10_000;

    private final JdbcTemplate jdbcTemplate;
    private final PlatformTransactionManager transactionManager;
    private final TransactionTemplate transactions;
    private final AdvisoryLocks locks;
    private final String table;

    public JdbcProcessedMessages(
            DataSource dataSource,
            PlatformTransactionManager transactionManager,
            MessagingTables tables
    ) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.transactionManager = transactionManager;
        this.transactions = new TransactionTemplate(transactionManager);
        this.locks = new AdvisoryLocks(jdbcTemplate, tables.schema());
        this.table = tables.qualifiedName(Table.PROCESSED_MESSAGES);
    }

    @Override
    public void handleOnce(UUID eventId, Handling handling) throws Exception {
        TransactionStatus transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
        try {
            if (register(eventId)) {
                handling.run();
            } else {
                log.info("Message '{}' was already processed and is ignored", eventId);
            }
        } catch (Throwable failure) {
            rollback(transaction, failure);
            throw failure;
        }
        transactionManager.commit(transaction);
    }

    // Apaga um lote e diz se ainda pode haver outro.
    boolean deleteOlderThan(Duration age) {
        return Boolean.TRUE.equals(transactions.execute(transaction -> jdbcTemplate.update(
                "DELETE FROM " + table + " WHERE id_evento IN (SELECT id_evento FROM " + table
                        + " WHERE dt_processamento < now() - make_interval(secs => ?) LIMIT ?)",
                age.toSeconds(), CLEANING_BATCH
        ) == CLEANING_BATCH));
    }

    public void clear() {
        transactions.executeWithoutResult(transaction -> jdbcTemplate.update("DELETE FROM " + table));
    }

    // Sem a trava, gravar o id esperaria o fim do outro tratamento, que pode durar mais que o limite de uma consulta.
    private boolean register(UUID eventId) {
        if (!locks.tryLock("processed:" + eventId)) {
            throw new RetryLaterException("the same message is being handled", WAIT_FOR_THE_OTHER_HANDLING);
        }
        return jdbcTemplate.update("INSERT INTO " + table + " (id_evento) VALUES (?) ON CONFLICT DO NOTHING", eventId) == 1;
    }

    private void rollback(TransactionStatus transaction, Throwable failure) {
        try {
            transactionManager.rollback(transaction);
        } catch (RuntimeException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }
}
