package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class AdvisoryLocksTest {

    private static final String SUBJECT = "subject";
    private static final String SCHEMA = "service";
    private static final String OTHER_SCHEMA = "other_service";

    @Test
    void separatesTheServicesThatShareTheDatabase() {
        MessagingDatabase.service(MessagingDatabase.newSchema(), (topic, key, body) -> { }).run(context -> {
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            TransactionTemplate transactions = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));

            transactions.executeWithoutResult(transaction -> {
                assertThat(new AdvisoryLocks(jdbcTemplate, SCHEMA).tryLock(SUBJECT)).isTrue();
                assertThat(tryLockInAnotherTransaction(transactions, new AdvisoryLocks(jdbcTemplate, SCHEMA))).isFalse();
                assertThat(tryLockInAnotherTransaction(transactions, new AdvisoryLocks(jdbcTemplate, OTHER_SCHEMA))).isTrue();
            });
        });
    }

    private static boolean tryLockInAnotherTransaction(TransactionTemplate transactions, AdvisoryLocks locks) {
        return CompletableFuture.supplyAsync(() -> transactions.execute(transaction -> locks.tryLock(SUBJECT))).join();
    }
}
