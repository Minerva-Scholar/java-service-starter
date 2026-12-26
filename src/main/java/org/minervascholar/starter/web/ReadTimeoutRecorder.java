package org.minervascholar.starter.web;

import com.zaxxer.hikari.SQLExceptionOverride;
import java.sql.SQLException;

// Depois do tempo esgotado, o pool descarta a conexão e a falha do rollback substitui a original, que se perde.
// Cada falha substitui a anotação anterior, para que uma conexão perdida mais tarde não pareça tempo esgotado.
public class ReadTimeoutRecorder implements SQLExceptionOverride {

    @java.lang.Override
    public Override adjudicate(SQLException exception) {
        DatabaseReadTimeoutRecord.updateCurrentRequest(DatabaseFailure.isReadTimeout(exception));
        return Override.CONTINUE_EVICT;
    }
}
