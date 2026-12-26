package org.minervascholar.starter.web;

import java.util.Map;

public record HealthResponse(String status, Map<String, String> dependencies) {

    public static final String STATUS_UP = "UP";
    public static final String STATUS_DOWN = "DOWN";
    public static final String STATUS_DEGRADED = "DEGRADED";

    public static HealthResponse up() {
        return new HealthResponse(STATUS_UP, Map.of());
    }

    public static HealthResponse up(Map<String, String> dependencies) {
        return new HealthResponse(STATUS_UP, dependencies);
    }

    public static HealthResponse degraded(Map<String, String> dependencies) {
        return new HealthResponse(STATUS_DEGRADED, dependencies);
    }
}
