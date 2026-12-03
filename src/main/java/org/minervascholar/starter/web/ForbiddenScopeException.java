package org.minervascholar.starter.web;

public class ForbiddenScopeException extends RuntimeException {

    private final String scope;

    public ForbiddenScopeException(String scope) {
        super("Missing required scope: " + scope);
        this.scope = scope;
    }

    public String getScope() {
        return scope;
    }
}
