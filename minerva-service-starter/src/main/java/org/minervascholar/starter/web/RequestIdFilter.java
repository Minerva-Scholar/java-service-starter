package org.minervascholar.starter.web;

import io.opentelemetry.api.trace.Span;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String MDC_REQUEST_ID = "requestId";
    public static final String SPAN_ATTR_REQUEST_ID = "http.request.id";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String requestId = RequestContextExtractor.header(request, RequestContextExtractor.HEADER_REQUEST_ID);
        if (requestId == null) {
            filterChain.doFilter(request, response);
            return;
        }
        Span.current().setAttribute(SPAN_ATTR_REQUEST_ID, requestId);
        response.setHeader(RequestContextExtractor.HEADER_REQUEST_ID, requestId);
        try (MdcEntry ignored = MdcEntry.put(MDC_REQUEST_ID, requestId)) {
            filterChain.doFilter(request, response);
        }
    }
}
