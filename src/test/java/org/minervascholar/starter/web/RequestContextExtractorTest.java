package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RequestContextExtractorTest {

    private final RequestContextExtractor extractor = new RequestContextExtractor();

    @Test
    void extractsAllContextHeaders() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_ID, "user-123");
        request.addHeader(RequestContextExtractor.HEADER_USER_EMAIL, "student@minerva.edu");
        request.addHeader(RequestContextExtractor.HEADER_USER_SCOPE, "student");
        request.addHeader(RequestContextExtractor.HEADER_REQUEST_ID, "req-456");

        RequestContext context = extractor.extract(request);

        assertThat(context.userId()).isEqualTo("user-123");
        assertThat(context.userEmail()).isEqualTo("student@minerva.edu");
        assertThat(context.userScope()).isEqualTo("student");
        assertThat(context.requestId()).isEqualTo("req-456");
    }

    @Test
    void returnsNullFieldsWhenHeadersAreAbsent() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        RequestContext context = extractor.extract(request);

        assertThat(context.userId()).isNull();
        assertThat(context.userEmail()).isNull();
        assertThat(context.userScope()).isNull();
        assertThat(context.requestId()).isNull();
    }
}
