package org.minervascholar.starter.access;

import java.util.List;

public record AccessPolicy(String service, List<AccessPolicyEndpoint> endpoints) {

    public AccessPolicy {
        endpoints = List.copyOf(endpoints);
    }
}
