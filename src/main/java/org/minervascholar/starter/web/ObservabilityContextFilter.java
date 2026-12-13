package org.minervascholar.starter.web;

import io.opentelemetry.api.trace.Span;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class ObservabilityContextFilter extends OncePerRequestFilter {

    public static final String MDC_REQUEST_ID = "requestId";
    public static final String MDC_USER_ID = "userId";
    public static final String SPAN_ATTR_REQUEST_ID = "http.request.id";
    public static final String SPAN_ATTR_USER_ID = "enduser.id";


    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String requestId = trimmedHeader(request, RequestContextExtractor.HEADER_REQUEST_ID);
        String userId = trimmedHeader(request, RequestContextExtractor.HEADER_USER_ID);
        String previousRequestId = MDC.get(MDC_REQUEST_ID);
        String previousUserId = MDC.get(MDC_USER_ID);
        Span currentSpan = Span.current();

        try {
            if (requestId != null) {
                MDC.put(MDC_REQUEST_ID, requestId);
                currentSpan.setAttribute(SPAN_ATTR_REQUEST_ID, requestId);
                response.setHeader(RequestContextExtractor.HEADER_REQUEST_ID, requestId);
            }
            if (userId != null) {
                MDC.put(MDC_USER_ID, userId);
                currentSpan.setAttribute(SPAN_ATTR_USER_ID, userId);
            }
            filterChain.doFilter(request, response);
        } finally {
            restoreMdc(MDC_REQUEST_ID, previousRequestId);
            restoreMdc(MDC_USER_ID, previousUserId);
        }
    }

    private static String trimmedHeader(HttpServletRequest request, String name) {
        String value = request.getHeader(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void restoreMdc(String key, String previousValue) {
        if (previousValue == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, previousValue);
        }
    }
}
