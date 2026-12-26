package org.minervascholar.starter.access;

import java.util.List;

public record AccessPolicyEndpoint(String method, String path, AccessRule access, List<String> scopes) {

    public static final String ANY_METHOD = "*";

    public AccessPolicyEndpoint {
        scopes = List.copyOf(scopes);
    }
}
