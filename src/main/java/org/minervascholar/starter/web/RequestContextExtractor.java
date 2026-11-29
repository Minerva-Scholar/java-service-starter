package org.minervascholar.starter.web;

import jakarta.servlet.http.HttpServletRequest;

public class RequestContextExtractor {

    public static final String HEADER_USER_ID = "X-User-Id";
    public static final String HEADER_USER_EMAIL = "X-User-Email";
    public static final String HEADER_USER_SCOPE = "X-User-Scope";
    public static final String HEADER_TENANT_ID = "X-Tenant-Id";
    public static final String HEADER_ACCOUNT_TYPE = "X-Account-Type";
    public static final String HEADER_REQUEST_ID = "X-Request-Id";

    public RequestContext extract(HttpServletRequest request) {
        return new RequestContext(
                request.getHeader(HEADER_USER_ID),
                request.getHeader(HEADER_USER_EMAIL),
                request.getHeader(HEADER_USER_SCOPE),
                request.getHeader(HEADER_TENANT_ID),
                request.getHeader(HEADER_ACCOUNT_TYPE),
                request.getHeader(HEADER_REQUEST_ID)
        );
    }
}
