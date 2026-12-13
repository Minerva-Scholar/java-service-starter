package org.minervascholar.starter.web;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.util.StringUtils;

public final class RequestContext {

    private final String userId;
    private final String userEmail;
    private final String tenantId;
    private final String accountType;
    private final List<String> profiles;
    private final String requestId;

    public RequestContext(
            String userId,
            String userEmail,
            String tenantId,
            String accountType,
            List<String> profiles,
            String requestId
    ) {
        this.userId = userId;
        this.userEmail = userEmail;
        this.tenantId = tenantId;
        this.accountType = accountType;
        this.profiles = profiles == null ? null : List.copyOf(profiles);
        this.requestId = requestId;
    }

    public String userId() {
        return require(userId, RequestContextExtractor.HEADER_USER_ID);
    }

    public String userEmail() {
        return require(userEmail, RequestContextExtractor.HEADER_USER_EMAIL);
    }

    public Optional<String> tenantId() {
        return optional(tenantId);
    }

    public Optional<String> accountType() {
        return optional(accountType);
    }

    public List<String> profiles() {
        if (profiles == null) {
            throw missingHeader(RequestContextExtractor.HEADER_USER_PROFILES);
        }
        return profiles;
    }

    public String requestId() {
        return requestId;
    }

    public UUID requireUserIdAsUuid() {
        String value = userId();
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new UnauthorizedException("Invalid authenticated user identifier.");
        }
    }

    private static String require(String value, String header) {
        if (!StringUtils.hasText(value)) {
            throw missingHeader(header);
        }
        return value;
    }

    private static Optional<String> optional(String value) {
        return StringUtils.hasText(value) ? Optional.of(value) : Optional.empty();
    }

    private static UnauthorizedException missingHeader(String header) {
        return new UnauthorizedException("Missing authenticated user header " + header + ".");
    }
}
