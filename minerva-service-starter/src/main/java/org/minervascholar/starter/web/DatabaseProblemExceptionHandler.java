package org.minervascholar.starter.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.ProblemDetail;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.NestedTransactionNotSupportedException;
import org.springframework.transaction.TransactionSuspensionNotSupportedException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Estende o handler padrão porque, num advice separado, o Spring casaria a causa antes do tipo da exceção lançada,
// e uma DomainException causada pelo banco perderia o próprio status.
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
@RestControllerAdvice
public class DatabaseProblemExceptionHandler extends DefaultProblemExceptionHandler {

    @ExceptionHandler(CannotCreateTransactionException.class)
    public ProblemDetail handleTransactionNotCreated(CannotCreateTransactionException exception) {
        return unavailableOrTimedOut(exception);
    }

    // Subclasses de CannotCreateTransactionException que indicam erro de programação, e não banco fora do ar.
    @ExceptionHandler({
            NestedTransactionNotSupportedException.class,
            TransactionSuspensionNotSupportedException.class
    })
    public ProblemDetail handleUnsupportedTransaction(CannotCreateTransactionException exception) {
        return handleUnexpected(exception);
    }

    // O Spring também classifica assim o comando que passa de um limite do banco, e repetir não resolve.
    @ExceptionHandler(DataAccessResourceFailureException.class)
    public ProblemDetail handleResourceFailure(DataAccessResourceFailureException exception) {
        return DatabaseFailure.isProgramLimitExceeded(exception)
                ? handleUnexpected(exception)
                : unavailableOrTimedOut(exception);
    }

    // Quando a conexão cai no meio da transação, a falha do rollback substitui a original e chega sem classificação.
    @ExceptionHandler({UncategorizedDataAccessException.class, TransactionSystemException.class})
    public ProblemDetail handleUncategorizedFailure(Exception exception) {
        if (DatabaseFailure.isTransactionTimeout(exception)) {
            return handleDatabaseTimeout(exception);
        }
        return DatabaseFailure.isLostConnection(exception)
                ? unavailableOrTimedOut(exception)
                : handleUnexpected(exception);
    }

    @ExceptionHandler({QueryTimeoutException.class, TransactionTimedOutException.class})
    public ProblemDetail handleDatabaseTimeout(Exception exception) {
        return DependencyProblems.gatewayTimeout(exception);
    }

    private static boolean discardedAfterReadTimeout(Exception exception) {
        return DatabaseFailure.isDiscardedConnection(exception) && DatabaseReadTimeoutRecord.existsInCurrentRequest();
    }

    private static ProblemDetail unavailableOrTimedOut(Exception exception) {
        return DatabaseFailure.isReadTimeout(exception) || discardedAfterReadTimeout(exception)
                ? DependencyProblems.gatewayTimeout(exception)
                : DependencyProblems.serviceUnavailable(exception);
    }
}
