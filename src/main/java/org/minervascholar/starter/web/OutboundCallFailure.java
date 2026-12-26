package org.minervascholar.starter.web;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Locale;
import org.springframework.web.client.RestClientException;

enum OutboundCallFailure {

    NOT_CONNECTED,
    READ_TIMEOUT,
    OTHER;

    private static final String CONNECT_MESSAGE_PREFIX = "connect";

    static OutboundCallFailure of(RestClientException exception) {
        for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
            if (isNotConnected(cause)) {
                return NOT_CONNECTED;
            }
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return READ_TIMEOUT;
            }
        }
        return OTHER;
    }

    private static boolean isNotConnected(Throwable cause) {
        return cause instanceof ConnectException
                || cause instanceof UnknownHostException
                || cause instanceof NoRouteToHostException
                || cause instanceof HttpConnectTimeoutException
                || cause instanceof SocketTimeoutException timeout && isConnectTimeout(timeout);
    }

    // O HttpURLConnection usa SocketTimeoutException nos dois tempos, e só a mensagem diz qual deles acabou.
    private static boolean isConnectTimeout(SocketTimeoutException timeout) {
        String message = timeout.getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).startsWith(CONNECT_MESSAGE_PREFIX);
    }
}
