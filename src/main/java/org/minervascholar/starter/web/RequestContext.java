package org.minervascholar.starter.web;

import java.util.Arrays;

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
}
