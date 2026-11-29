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
        request.addHeader(RequestContextExtractor.HEADER_USER_SCOPE, "booking:read room:write");
        request.addHeader(RequestContextExtractor.HEADER_TENANT_ID, "tenant-minerva");
        request.addHeader(RequestContextExtractor.HEADER_ACCOUNT_TYPE, "PERSONAL");
        request.addHeader(RequestContextExtractor.HEADER_REQUEST_ID, "req-456");

        RequestContext context = extractor.extract(request);

        assertThat(context.userId()).isEqualTo("user-123");
        assertThat(context.userEmail()).isEqualTo("student@minerva.edu");
        assertThat(context.userScope()).isEqualTo("booking:read room:write");
        assertThat(context.tenantId()).isEqualTo("tenant-minerva");
        assertThat(context.accountType()).isEqualTo("PERSONAL");
        assertThat(context.requestId()).isEqualTo("req-456");
    }

    @Test
    void returnsNullFieldsWhenHeadersAreAbsent() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        RequestContext context = extractor.extract(request);

        assertThat(context.userId()).isNull();
        assertThat(context.userEmail()).isNull();
        assertThat(context.userScope()).isNull();
        assertThat(context.tenantId()).isNull();
        assertThat(context.accountType()).isNull();
        assertThat(context.requestId()).isNull();
    }

    @Test
    void hasScopeMatchesExactSpaceDelimitedTokenOnly() {
        RequestContext context = new RequestContext(
                "user-123",
                "student@minerva.edu",
                "  booking:read   booking:read:all  room:write ",
                "tenant-minerva",
                "PERSONAL",
                "req-456"
        );

        assertThat(context.hasScope("booking:read")).isTrue();
        assertThat(context.hasScope("booking:read:all")).isTrue();
        assertThat(context.hasScope("room:write")).isTrue();
        assertThat(context.hasScope("read")).isFalse();
        assertThat(context.hasScope("booking")).isFalse();
        assertThat(context.hasScope("booking:write")).isFalse();
        assertThat(context.hasScope("booking:read room:write")).isFalse();
    }

    @Test
    void hasScopeAvoidsSubstringFalsePositives() {
        RequestContext context = new RequestContext(
                "user-123",
                "student@minerva.edu",
                "booking:read:all",
                "tenant-minerva",
                "INSTITUTIONAL",
                "req-456"
        );

        assertThat(context.hasScope("booking:read:all")).isTrue();
        assertThat(context.hasScope("booking:read")).isFalse();
        assertThat(context.hasScope("read")).isFalse();
    }

    @Test
    void hasScopeReturnsFalseWhenUserScopeOrTargetScopeIsNullOrBlank() {
        RequestContext nullScope = new RequestContext(null, null, null, null, null, null);
        RequestContext blankScope = new RequestContext(null, null, "   ", null, null, null);
        RequestContext validScope = new RequestContext(null, null, "booking:read", null, null, null);

        assertThat(nullScope.hasScope("booking:read")).isFalse();
        assertThat(blankScope.hasScope("booking:read")).isFalse();
        assertThat(validScope.hasScope(null)).isFalse();
        assertThat(validScope.hasScope("")).isFalse();
        assertThat(validScope.hasScope("   ")).isFalse();
    }
}
