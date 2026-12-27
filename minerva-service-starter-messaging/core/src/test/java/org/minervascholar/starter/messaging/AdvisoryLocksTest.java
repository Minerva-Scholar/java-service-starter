package org.minervascholar.starter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class AdvisoryLocksTest {

    private static final int ROUNDS = 200;
    private static final long LIMIT_SECONDS = 20;
    private static final String FIRST = "first";
    private static final String SECOND = "second";
    private static final String SCHEMA = "service";
    private static final String OTHER_SCHEMA = "other_service";

    @Test
    void neverWaitsInACircle() {
        MessagingDatabase.service(MessagingDatabase.newSchema(), (topic, key, body) -> { }).run(context -> {
            AdvisoryLocks locks = new AdvisoryLocks(context.getBean(JdbcTemplate.class), SCHEMA);
            TransactionTemplate transactions = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            CyclicBarrier together = new CyclicBarrier(2);

            CompletableFuture<Void> one = lockRepeatedly(transactions, locks, together, List.of(FIRST, SECOND));
            CompletableFuture<Void> other = lockRepeatedly(transactions, locks, together, List.of(SECOND, FIRST));

            assertThat(CompletableFuture.allOf(one, other)).succeedsWithin(LIMIT_SECONDS, TimeUnit.SECONDS);
        });
    }

    @Test
    void separatesTheServicesThatShareTheDatabase() {
        MessagingDatabase.service(MessagingDatabase.newSchema(), (topic, key, body) -> { }).run(context -> {
            JdbcTemplate jdbcTemplate = context.getBean(JdbcTemplate.class);
            TransactionTemplate transactions = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));

            transactions.executeWithoutResult(transaction -> {
                assertThat(new AdvisoryLocks(jdbcTemplate, SCHEMA).tryLock(FIRST)).isTrue();
                assertThat(tryLockInAnotherTransaction(transactions, new AdvisoryLocks(jdbcTemplate, SCHEMA))).isFalse();
                assertThat(tryLockInAnotherTransaction(transactions, new AdvisoryLocks(jdbcTemplate, OTHER_SCHEMA))).isTrue();
            });
        });
    }

    private static boolean tryLockInAnotherTransaction(TransactionTemplate transactions, AdvisoryLocks locks) {
        return CompletableFuture.supplyAsync(() -> transactions.execute(transaction -> locks.tryLock(FIRST))).join();
    }

    private static CompletableFuture<Void> lockRepeatedly(
            TransactionTemplate transactions, AdvisoryLocks locks, CyclicBarrier together, List<String> subjects
    ) {
        return CompletableFuture.runAsync(() -> {
            for (int round = 0; round < ROUNDS; round++) {
                transactions.executeWithoutResult(transaction -> {
                    awaitOther(together);
                    locks.lockAll(subjects);
                });
            }
        });
    }

    private static void awaitOther(CyclicBarrier together) {
        try {
            together.await(LIMIT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
