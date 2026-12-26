package org.minervascholar.starter.web;

import java.sql.SQLException;
import java.util.Set;
import java.util.function.Predicate;

final class DatabaseFailure {

    private static final String CONNECTION_EXCEPTION_CLASS = "08";
    private static final String PROGRAM_LIMIT_EXCEEDED_CLASS = "54";
    private static final Set<String> SERVER_SHUTDOWN_STATES = Set.of("57P01", "57P02", "57P03");
    private static final String CLOSED_CONNECTION_MESSAGE = "Connection is closed";

    private DatabaseFailure() {
    }

    static boolean isLostConnection(Throwable exception) {
        return hasSqlCause(exception, DatabaseFailure::reportsLostConnection);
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
        if (state == null) {
            // O Hikari informa a conexão que ele já descartou só pela mensagem, sem SQLState.
            return CLOSED_CONNECTION_MESSAGE.equals(exception.getMessage());
        }
        return state.startsWith(CONNECTION_EXCEPTION_CLASS) || SERVER_SHUTDOWN_STATES.contains(state);
    }
}
