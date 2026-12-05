package org.minervascholar.starter.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class HealthResponseTest {

    private static final String DEPENDENCY_NAME = "database";

    @Test
    void createsUpWithoutDependencies() {
        HealthResponse up = HealthResponse.up();

        assertThat(up.status()).isEqualTo(HealthResponse.STATUS_UP);
        assertThat(up.dependencies()).isEmpty();
    }

    @Test
    void createsUpAndDegradedResponses() {
        HealthResponse up = HealthResponse.up(Map.of(DEPENDENCY_NAME, HealthResponse.STATUS_UP));
        HealthResponse degraded = HealthResponse.degraded(Map.of(DEPENDENCY_NAME, HealthResponse.STATUS_DOWN));

        assertThat(up.status()).isEqualTo(HealthResponse.STATUS_UP);
        assertThat(up.dependencies()).containsEntry(DEPENDENCY_NAME, HealthResponse.STATUS_UP);

        assertThat(degraded.status()).isEqualTo(HealthResponse.STATUS_DEGRADED);
        assertThat(degraded.dependencies()).containsEntry(DEPENDENCY_NAME, HealthResponse.STATUS_DOWN);
    }
}
