package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RequestContextExtractorTest {

    private static final String USER_ID = "user-123";
    private static final String USER_EMAIL = "student@minerva.edu";
    private static final String TENANT_ID = "tenant-minerva";
    private static final String ACCOUNT_TYPE = "STUDENT";
    private static final String REQUEST_ID = "req-456";
    private static final String PROFILE_STUDENT = "profile:student";
    private static final String PROFILE_MONITOR = "profile:academic:monitor";
    private static final String BLANK = "   ";

    private final RequestContextExtractor extractor = new RequestContextExtractor();

    @Test
    void extractsAllContextHeaders() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_ID, USER_ID);
        request.addHeader(RequestContextExtractor.HEADER_USER_EMAIL, USER_EMAIL);
        request.addHeader(RequestContextExtractor.HEADER_TENANT_ID, TENANT_ID);
        request.addHeader(RequestContextExtractor.HEADER_ACCOUNT_TYPE, ACCOUNT_TYPE);
        request.addHeader(RequestContextExtractor.HEADER_USER_PROFILES, PROFILE_STUDENT + " " + PROFILE_MONITOR);
        request.addHeader(RequestContextExtractor.HEADER_REQUEST_ID, REQUEST_ID);

        RequestContext context = extractor.extract(request);

        assertThat(context.userId()).isEqualTo(USER_ID);
        assertThat(context.userEmail()).isEqualTo(USER_EMAIL);
        assertThat(context.tenantId()).contains(TENANT_ID);
        assertThat(context.accountType()).contains(ACCOUNT_TYPE);
        assertThat(context.profiles()).containsExactly(PROFILE_STUDENT, PROFILE_MONITOR);
        assertThat(context.requestId()).isEqualTo(REQUEST_ID);
    }

    @Test
    void splitsProfilesOnAnyWhitespaceAndRemovesDuplicates() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_PROFILES,
                "  " + PROFILE_STUDENT + "   " + PROFILE_MONITOR + " " + PROFILE_STUDENT + " ");

        RequestContext context = extractor.extract(request);

        assertThat(context.profiles()).containsExactly(PROFILE_STUDENT, PROFILE_MONITOR);
    }

    @Test
    void readsEmptyProfilesHeaderAsEmptyList() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_PROFILES, "");

        RequestContext context = extractor.extract(request);

        assertThat(context.profiles()).isEmpty();
    }

    @Test
    void trimsSingleValueHeaders() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_ID, " " + USER_ID + " ");

        RequestContext context = extractor.extract(request);

        assertThat(context.userId()).isEqualTo(USER_ID);
    }

    @Test
    void returnsNullRequestIdWhenHeaderIsAbsent() {
        RequestContext context = extractor.extract(new MockHttpServletRequest());

        assertThat(context.requestId()).isNull();
    }

    @Test
    void failsWhenAccessingAbsentUserData() {
        RequestContext context = extractor.extract(new MockHttpServletRequest());

        assertMissingHeader(context::userId, RequestContextExtractor.HEADER_USER_ID);
        assertMissingHeader(context::userEmail, RequestContextExtractor.HEADER_USER_EMAIL);
        assertMissingHeader(context::profiles, RequestContextExtractor.HEADER_USER_PROFILES);
        assertMissingHeader(context::requireUserIdAsUuid, RequestContextExtractor.HEADER_USER_ID);
    }

    @Test
    void returnsEmptyTenantAndAccountTypeWhenHeadersAreAbsent() {
        RequestContext context = extractor.extract(new MockHttpServletRequest());

        assertThat(context.tenantId()).isEmpty();
        assertThat(context.accountType()).isEmpty();
    }

    @Test
    void treatsBlankTenantAndAccountTypeAsAbsent() {
        RequestContext context = new RequestContext(null, null, BLANK, BLANK, null, null);

        assertThat(context.tenantId()).isEmpty();
        assertThat(context.accountType()).isEmpty();
    }

    @Test
    void treatsBlankUserHeaderAsAbsent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(RequestContextExtractor.HEADER_USER_EMAIL, BLANK);

        RequestContext context = extractor.extract(request);

        assertMissingHeader(context::userEmail, RequestContextExtractor.HEADER_USER_EMAIL);
    }

    @Test
    void keepsProfilesImmutable() {
        RequestContext context = new RequestContext(null, null, null, null, List.of(PROFILE_STUDENT), null);

        assertThatThrownBy(() -> context.profiles().add(PROFILE_MONITOR))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static void assertMissingHeader(Runnable access, String header) {
        assertThatThrownBy(access::run)
                .isInstanceOf(UnauthorizedException.class)
                .hasMessageContaining(header);
    }
}
