package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.sdk.trace.ReadableSpan;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;

@SpringBootTest(properties = "spring.application.name=observability")
@AutoConfigureMockMvc
class ObservabilityFiltersTest {

    private static final int GATEWAY_AUTHENTICATION_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    private static final String ENDPOINT = "/test/observability";
    private static final String REJECTED_ENDPOINT = "/test/observability/rejected";
    private static final String HEADER_AUTHENTICATED_USER = "X-Test-Authenticated-User";
    private static final String HEADER_TRACEPARENT = "traceparent";
    private static final String SAMPLED_TRACEPARENT = "00-0af7651916cd43dd8448eb211c80319c-b7ad6b7169203331-01";
    private static final String REQUEST_ID = "req-abc-123";
    private static final String USER_ID = "usr-xyz-999";
    private static final String PREVIOUS_REQUEST_ID = "previous-request";
    private static final String PREVIOUS_USER_ID = "previous-user";
    private static final Snapshot EMPTY = new Snapshot(null, null, null, null);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthenticationFilter authenticationFilter;

    @Autowired
    private SampleController controller;

    @BeforeEach
    void clearSnapshots() {
        authenticationFilter.snapshot = null;
        controller.snapshot = null;
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void requestIdIsAvailableBeforeAuthenticationAndUserIdAfterIt() throws Exception {
        mockMvc.perform(request(ENDPOINT)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID)
                        .header(HEADER_AUTHENTICATED_USER, USER_ID))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID));

        assertThat(authenticationFilter.snapshot).isEqualTo(new Snapshot(REQUEST_ID, null, REQUEST_ID, null));
        assertThat(controller.snapshot).isEqualTo(new Snapshot(REQUEST_ID, USER_ID, REQUEST_ID, USER_ID));
        assertMdc(null, null);
    }

    @Test
    void responseKeepsRequestIdWhenAuthenticationEndsTheChain() throws Exception {
        mockMvc.perform(request(REJECTED_ENDPOINT)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID));

        assertThat(authenticationFilter.snapshot).isEqualTo(new Snapshot(REQUEST_ID, null, REQUEST_ID, null));
        assertThat(controller.snapshot).isNull();
        assertMdc(null, null);
    }

    @Test
    void ignoresMissingHeaders() throws Exception {
        mockMvc.perform(request(ENDPOINT))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(RequestContextExtractor.HEADER_REQUEST_ID));

        assertThat(controller.snapshot).isEqualTo(EMPTY);
    }

    @Test
    void restoresPreviousValues() throws Exception {
        MDC.put(RequestIdFilter.MDC_REQUEST_ID, PREVIOUS_REQUEST_ID);
        MDC.put(UserIdFilter.MDC_USER_ID, PREVIOUS_USER_ID);

        mockMvc.perform(request(ENDPOINT)
                        .header(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID)
                        .header(RequestContextExtractor.HEADER_USER_ID, USER_ID))
                .andExpect(status().isOk());

        assertThat(controller.snapshot.requestId()).isEqualTo(REQUEST_ID);
        assertThat(controller.snapshot.userId()).isEqualTo(USER_ID);
        assertMdc(PREVIOUS_REQUEST_ID, PREVIOUS_USER_ID);
    }

    private static MockHttpServletRequestBuilder request(String path) {
        return get(path).header(HEADER_TRACEPARENT, SAMPLED_TRACEPARENT);
    }

    private static void assertMdc(String requestId, String userId) {
        assertThat(MDC.get(RequestIdFilter.MDC_REQUEST_ID)).isEqualTo(requestId);
        assertThat(MDC.get(UserIdFilter.MDC_USER_ID)).isEqualTo(userId);
    }

    private record Snapshot(String requestId, String userId, String spanRequestId, String spanUserId) {

        static Snapshot take() {
            ReadableSpan span = (ReadableSpan) Span.current();
            return new Snapshot(
                    MDC.get(RequestIdFilter.MDC_REQUEST_ID),
                    MDC.get(UserIdFilter.MDC_USER_ID),
                    span.getAttribute(AttributeKey.stringKey(RequestIdFilter.SPAN_ATTR_REQUEST_ID)),
                    span.getAttribute(AttributeKey.stringKey(UserIdFilter.SPAN_ATTR_USER_ID))
            );
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({AuthenticationFilter.class, SampleController.class})
    static class TestApplication {
    }

    @Order(GATEWAY_AUTHENTICATION_ORDER)
    static class AuthenticationFilter extends OncePerRequestFilter {

        private Snapshot snapshot;

        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain
        ) throws ServletException, IOException {
            snapshot = Snapshot.take();
            if (REJECTED_ENDPOINT.equals(request.getRequestURI())) {
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                return;
            }
            filterChain.doFilter(withAuthenticatedUser(request), response);
        }

        private static HttpServletRequest withAuthenticatedUser(HttpServletRequest request) {
            String authenticatedUser = request.getHeader(HEADER_AUTHENTICATED_USER);
            if (authenticatedUser == null) {
                return request;
            }
            return new HttpServletRequestWrapper(request) {
                @Override
                public String getHeader(String name) {
                    return RequestContextExtractor.HEADER_USER_ID.equalsIgnoreCase(name)
                            ? authenticatedUser
                            : super.getHeader(name);
                }
            };
        }
    }

    @RestController
    static class SampleController {

        private Snapshot snapshot;

        @GetMapping(ENDPOINT)
        void takeSnapshot() {
            snapshot = Snapshot.take();
        }
    }
}
