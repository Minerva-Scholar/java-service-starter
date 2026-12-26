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

@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class UserIdFilter extends OncePerRequestFilter {

    public static final String MDC_USER_ID = "userId";
    public static final String SPAN_ATTR_USER_ID = "enduser.id";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String userId = RequestContextExtractor.header(request, RequestContextExtractor.HEADER_USER_ID);
        if (userId == null) {
            filterChain.doFilter(request, response);
            return;
        }
        Span.current().setAttribute(SPAN_ATTR_USER_ID, userId);
        try (MdcEntry ignored = MdcEntry.put(MDC_USER_ID, userId)) {
            filterChain.doFilter(request, response);
        }
    }
}
