package org.minervascholar.starter.messaging;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.Configuration;
import org.springframework.beans.factory.InitializingBean;

public class MessagingTables implements InitializingBean {

    public enum Table {
        PROCESSED_MESSAGES("tb_mensagem_processada", "mensagem_processada", "processed-messages"),
        OUTBOX("tb_outbox", "outbox", "outbox");

        private final String tableName;
        private final String historySuffix;
        private final String location;

        Table(String tableName, String historySuffix, String location) {
            this.tableName = tableName;
            this.historySuffix = historySuffix;
            this.location = location;
        }
    }

    private static final String HISTORY_PREFIX = "flyway_schema_history_";
    // As tabelas do serviço já existem no schema. A base abaixo da V1 permite começar um histórico novo ao lado delas.
    private static final String BASELINE_VERSION = "0";

    private final Configuration serviceMigrations;
    private final Set<Table> tables;
    private String schema;

    public MessagingTables(Flyway serviceMigrations, Set<Table> tables) {
        this.serviceMigrations = serviceMigrations.getConfiguration();
        this.tables = tables;
    }

    @Override
    public void afterPropertiesSet() throws SQLException {
        schema = resolveSchema();
        tables.forEach(this::migrate);
    }

    String schema() {
        return schema;
    }

    String qualifiedName(Table table) {
        return "\"" + schema.replace("\"", "\"\"") + "\"." + table.tableName;
    }

    // Só a conexão e o schema vêm do Flyway do serviço. As demais configurações valem para as migrations dele.
    private void migrate(Table table) {
        Flyway.configure(serviceMigrations.getClassLoader())
                .dataSource(serviceMigrations.getDataSource())
                .defaultSchema(schema)
                .createSchemas(false)
                .locations("classpath:db/messaging/" + table.location)
                .table(HISTORY_PREFIX + table.historySuffix)
                .baselineOnMigrate(true)
                .baselineVersion(BASELINE_VERSION)
                .load()
                .migrate();
    }

    private String resolveSchema() throws SQLException {
        if (serviceMigrations.getDefaultSchema() != null) {
            return serviceMigrations.getDefaultSchema();
        }
        if (serviceMigrations.getSchemas().length > 0) {
            return serviceMigrations.getSchemas()[0];
        }
        try (Connection connection = serviceMigrations.getDataSource().getConnection()) {
            return connection.getSchema();
        }
    }
}
