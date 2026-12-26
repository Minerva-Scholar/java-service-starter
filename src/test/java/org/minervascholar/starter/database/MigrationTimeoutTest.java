package org.minervascholar.starter.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.SocketTimeoutException;
import org.junit.jupiter.api.Test;
import org.minervascholar.starter.testing.AbstractPostgresIntegrationTest;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.test.context.TestPropertySource;

// O Flyway usa duas conexões, e a aplicação reutiliza as mesmas depois da migration, que dura mais que o limite.
@TestPropertySource(properties = {
        "spring.application.name=migration",
        "spring.datasource.hikari.maximum-pool-size=2",
        "spring.datasource.hikari.data-source-properties.socketTimeout=2",
        "spring.flyway.locations=classpath:db/slow-migration",
        "spring.flyway.default-schema=" + MigrationTimeoutTest.MIGRATION_SCHEMA
})
class MigrationTimeoutTest extends AbstractPostgresIntegrationTest {

    static final String MIGRATION_SCHEMA = "migrations";

    private static final String COUNT_MIGRATED_SQL = "SELECT count(*) FROM " + MIGRATION_SCHEMA + ".migrated_item";
    private static final String QUERY_AS_LONG_AS_THE_MIGRATION_SQL = "SELECT pg_sleep(4)";

    @Test
    void onlyTheMigrationExceedsTheLimit() {
        assertThat(jdbcTemplate.queryForObject(COUNT_MIGRATED_SQL, Integer.class)).isEqualTo(1);

        assertThatThrownBy(() -> jdbcTemplate.execute(QUERY_AS_LONG_AS_THE_MIGRATION_SQL))
                .hasRootCauseInstanceOf(SocketTimeoutException.class);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }
}
