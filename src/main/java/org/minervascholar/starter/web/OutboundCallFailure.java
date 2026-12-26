package org.minervascholar.starter.web;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Locale;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.UnknownContentTypeException;

enum OutboundCallFailure {

    NOT_CONNECTED,
    READ_TIMEOUT,
    INVALID_RESPONSE,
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
        return isInvalidResponse(exception) ? INVALID_RESPONSE : OTHER;
    }

    // Sem causa, a RestClientException indica um problema ao montar a requisição, que é erro do próprio serviço.
    private static boolean isInvalidResponse(RestClientException exception) {
        return exception instanceof RestClientResponseException
                || exception instanceof UnknownContentTypeException
                || exception.getCause() != null;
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
