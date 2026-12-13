package org.minervascholar.starter.web;

import java.util.List;
import java.util.UUID;

public record RequestContext(
        String userId,
        String userEmail,
        String tenantId,
        String accountType,
        List<String> profiles,
        String requestId
) {

    public RequestContext {
        profiles = profiles == null ? null : List.copyOf(profiles);
    }

    public UUID requireUserIdAsUuid() {
        if (userId == null || userId.isBlank()) {
            throw new UnauthorizedException("Missing authenticated user identifier.");
        }
        try {
            return UUID.fromString(userId.trim());
        } catch (IllegalArgumentException exception) {
            throw new UnauthorizedException("Invalid authenticated user identifier.");
        }
    }
}
