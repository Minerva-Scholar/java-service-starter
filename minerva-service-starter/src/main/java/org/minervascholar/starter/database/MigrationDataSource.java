package org.minervascholar.starter.database;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

// O pool devolve o limite original à conexão quando ela é liberada.
class MigrationDataSource extends DelegatingDataSource {

    private static final int NO_TIMEOUT = 0;

    MigrationDataSource(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return withoutTimeout(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return withoutTimeout(super.getConnection(username, password));
    }

    private static Connection withoutTimeout(Connection connection) throws SQLException {
        connection.setNetworkTimeout(Runnable::run, NO_TIMEOUT);
        return connection;
    }
}
