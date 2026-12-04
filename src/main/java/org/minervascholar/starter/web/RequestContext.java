package org.minervascholar.starter.web;

import java.util.Arrays;
import java.util.UUID;

public record RequestContext(
        String userId,
        String userEmail,
        String userScope,
        String tenantId,
        String accountType,
        String requestId
) {

    public boolean hasScope(String scope) {
        if (userScope == null || userScope.isBlank() || scope == null || scope.isBlank()) {
            return false;
        }
        return Arrays.stream(userScope.trim().split("\\s+"))
                .anyMatch(scope::equals);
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
