package org.minervascholar.starter.web;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

final class DatabaseReadTimeoutRecord {

    private static final String ATTRIBUTE = DatabaseReadTimeoutRecord.class.getName();

    private DatabaseReadTimeoutRecord() {
    }

    static void updateCurrentRequest(boolean timedOut) {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null) {
            return;
        }
        try {
            request.setAttribute(ATTRIBUTE, timedOut, RequestAttributes.SCOPE_REQUEST);
        } catch (IllegalStateException ignored) {
            // A requisição já terminou, e não há resposta para converter.
        }
    }

    static boolean existsInCurrentRequest() {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        return request != null && Boolean.TRUE.equals(request.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_REQUEST));
    }
}
