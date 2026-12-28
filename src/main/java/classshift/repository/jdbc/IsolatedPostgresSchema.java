package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseConfig;
import classshift.database.DatabaseException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/** Every connection sees only its own schema, even across repository instances. */
public final class IsolatedPostgresSchema extends ConnectionFactory implements AutoCloseable {
    private final String schema = "classshift_it_" + UUID.randomUUID().toString().replace("-", "");
    private boolean created;

    public IsolatedPostgresSchema() {
        super(DatabaseConfig.fromEnvironment());
    }

    public void initialize() throws SQLException, IOException {
        // The identifier is generated locally and contains only letters, digits and underscores.
        try (Connection connection = super.openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            created = true;
        }
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(Files.readString(Path.of("database/init/01_core_schema.sql")));
            statement.execute(Files.readString(Path.of("database/init/02_workflow_schema.sql")));
        }
    }

    public void loadDemo() throws IOException, SQLException {
        String seed = Files.readString(Path.of("database/seed/demo_data.sql"));
        String isolated = seed.replace("public.%I", schema + ".%I");
        if (isolated.contains("public.")) {
            throw new SQLException("Seed must target only the isolated schema.");
        }
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(isolated);
        }
    }

    @Override
    public Connection openConnection() {
        Connection connection = super.openConnection();
        try {
            connection.setSchema(schema);
            if (!schema.equals(connection.getSchema())) {
                throw new SQLException("Isolated schema is unavailable");
            }
            return connection;
        } catch (SQLException failure) {
            try {
                connection.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw new DatabaseException("Could not select the isolated schema.", failure);
        }
    }

    @Override
    public void close() throws SQLException {
        if (created) {
            try (Connection connection = super.openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
                created = false;
            }
        }
    }
}
