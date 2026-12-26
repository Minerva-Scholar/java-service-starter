package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionSystemException;

class DatabaseFailureTest {

    private static final String MESSAGE = "failure";
    private static final String CONNECTION_FAILURE_STATE = "08006";
    private static final String CONNECTION_NOT_ESTABLISHED_STATE = "08001";

    private static final SQLException READ_TIMEOUT = timeout(CONNECTION_FAILURE_STATE);
    private static final SQLException DISCARDED_CONNECTION = new SQLException("Connection is closed");

    @Test
    void recognizesReadTimeoutInTheCauses() {
        assertThat(DatabaseFailure.isReadTimeout(new IllegalStateException(READ_TIMEOUT))).isTrue();
    }

    @Test
    void recognizesReadTimeoutReplacedByRollbackFailure() {
        TransactionSystemException rollbackFailure = new TransactionSystemException(MESSAGE, DISCARDED_CONNECTION);
        rollbackFailure.initApplicationException(new IllegalStateException(READ_TIMEOUT));

        assertThat(DatabaseFailure.isReadTimeout(rollbackFailure)).isTrue();
    }

    @Test
    void connectTimeoutIsNotReadTimeout() {
        assertThat(DatabaseFailure.isReadTimeout(timeout(CONNECTION_NOT_ESTABLISHED_STATE))).isFalse();
    }

    @Test
    void poolWithoutConnectionIsNotReadTimeout() {
        assertThat(DatabaseFailure.isReadTimeout(new SQLTransientConnectionException(MESSAGE, READ_TIMEOUT))).isFalse();
    }

    @Test
    void lostConnectionIsNotReadTimeout() {
        assertThat(DatabaseFailure.isReadTimeout(new SQLException(MESSAGE, CONNECTION_FAILURE_STATE))).isFalse();
    }

    @Test
    void onlyConnectionDiscardedByThePoolIsDiscarded() {
        assertThat(DatabaseFailure.isDiscardedConnection(new IllegalStateException(DISCARDED_CONNECTION))).isTrue();
        assertThat(DatabaseFailure.isDiscardedConnection(READ_TIMEOUT)).isFalse();
    }

    private static SQLException timeout(String state) {
        return new SQLException(MESSAGE, state, new SocketTimeoutException(MESSAGE));
    }
}
