package org.minervascholar.starter.web;

import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.Set;
import java.util.function.Predicate;
import org.springframework.transaction.TransactionSystemException;

final class DatabaseFailure {

    private static final String CONNECTION_EXCEPTION_CLASS = "08";
    private static final String CONNECTION_NOT_ESTABLISHED_STATE = "08001";
    private static final String PROGRAM_LIMIT_EXCEEDED_CLASS = "54";
    private static final Set<String> SERVER_SHUTDOWN_STATES = Set.of("57P01", "57P02", "57P03");
    private static final String CLOSED_CONNECTION_MESSAGE = "Connection is closed";
    private static final String HIBERNATE_TRANSACTION_EXCEPTION = "org.hibernate.TransactionException";
    private static final String HIBERNATE_TIMEOUT_MESSAGE = "Transaction timeout expired";

    private DatabaseFailure() {
    }

    // Sem conexão livre no pool ou falha ao conectar, a operação não chegou a ser enviada, mesmo que a causa seja o tempo.
    static boolean isReadTimeout(Throwable exception) {
        if (exception instanceof TransactionSystemException failure && isReadTimeout(failure.getApplicationException())) {
            return true;
        }
        return !hasSqlCause(exception, SQLTransientConnectionException.class::isInstance)
                && hasSqlCause(exception, cause -> cause.getCause() instanceof SocketTimeoutException
                        && !CONNECTION_NOT_ESTABLISHED_STATE.equals(cause.getSQLState()));
    }

    // O Hikari informa a conexão que ele já descartou só pela mensagem, sem SQLState.
    static boolean isDiscardedConnection(Throwable exception) {
        return hasSqlCause(exception, cause ->
                cause.getSQLState() == null && CLOSED_CONNECTION_MESSAGE.equals(cause.getMessage()));
    }

    // O Hibernate confere o tempo da transação por conta própria e o informa só pela mensagem, na exceção geral dele.
    static boolean isTransactionTimeout(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (HIBERNATE_TRANSACTION_EXCEPTION.equals(cause.getClass().getName())
                    && HIBERNATE_TIMEOUT_MESSAGE.equals(cause.getMessage())) {
                return true;
            }
        }
        return false;
    }

    static boolean isLostConnection(Throwable exception) {
        return isDiscardedConnection(exception) || hasSqlCause(exception, DatabaseFailure::reportsLostConnection);
    }

    static boolean isProgramLimitExceeded(Throwable exception) {
        return hasSqlCause(exception, cause ->
                cause.getSQLState() != null && cause.getSQLState().startsWith(PROGRAM_LIMIT_EXCEEDED_CLASS));
    }

    private static boolean hasSqlCause(Throwable exception, Predicate<SQLException> condition) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException && condition.test(sqlException)) {
                return true;
            }
        }
        return false;
    }

    private static boolean reportsLostConnection(SQLException exception) {
        String state = exception.getSQLState();
        return state != null
                && (state.startsWith(CONNECTION_EXCEPTION_CLASS) || SERVER_SHUTDOWN_STATES.contains(state));
    }
}
