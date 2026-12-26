package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.net.SocketTimeoutException;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class ReadTimeoutRecorderTest {

    private static final String MESSAGE = "failure";
    private static final SQLException READ_TIMEOUT =
            new SQLException(MESSAGE, "08006", new SocketTimeoutException(MESSAGE));
    private static final SQLException SERVER_SHUTDOWN = new SQLException(MESSAGE, "57P01");

    private final ReadTimeoutRecorder recorder = new ReadTimeoutRecorder();
    private final ServletRequestAttributes request = new ServletRequestAttributes(new MockHttpServletRequest());

    @BeforeEach
    void startRequest() {
        RequestContextHolder.setRequestAttributes(request);
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void recordsOnlyReadTimeout() {
        recorder.adjudicate(SERVER_SHUTDOWN);
        assertThat(DatabaseReadTimeoutRecord.existsInCurrentRequest()).isFalse();

        recorder.adjudicate(READ_TIMEOUT);
        assertThat(DatabaseReadTimeoutRecord.existsInCurrentRequest()).isTrue();
    }

    @Test
    void laterFailureReplacesTheRecord() {
        recorder.adjudicate(READ_TIMEOUT);
        recorder.adjudicate(SERVER_SHUTDOWN);

        assertThat(DatabaseReadTimeoutRecord.existsInCurrentRequest()).isFalse();
    }

    @Test
    void ignoresFailureOutsideActiveRequest() {
        request.requestCompleted();
        assertThatCode(() -> recorder.adjudicate(READ_TIMEOUT)).doesNotThrowAnyException();

        RequestContextHolder.resetRequestAttributes();
        assertThatCode(() -> recorder.adjudicate(READ_TIMEOUT)).doesNotThrowAnyException();
    }
}
