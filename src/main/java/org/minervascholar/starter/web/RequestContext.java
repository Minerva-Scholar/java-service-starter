package org.minervascholar.starter.web;

public record RequestContext(
        String userId,
        String userEmail,
        String userScope,
        String requestId
) {
}
