package classshift.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;

public class ConnectionFactory {
    private final DatabaseConfig config;

    public ConnectionFactory(DatabaseConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /** Opens a new connection. The caller must close it with try-with-resources. */
    public Connection openConnection() {
        try {
            return DriverManager.getConnection(config.getJdbcUrl(), config.getUsername(), config.getPassword());
        } catch (SQLException failure) {
            throw new DatabaseException("Could not open a PostgreSQL connection.", failure);
        }
    }
}
