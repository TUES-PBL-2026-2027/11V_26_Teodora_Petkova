package classshift.database;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

class ConnectionFactoryIT {
    @Test
    void opensAndClosesIndependentConnectionsToConfiguredDatabase() throws SQLException {
        DatabaseConfig config = DatabaseConfig.fromEnvironment();
        ConnectionFactory factory = new ConnectionFactory(config);
        Connection first = factory.openConnection();
        try (first;
             PreparedStatement statement = first.prepareStatement("SELECT 1");
             ResultSet result = statement.executeQuery()) {
            assertTrue(result.next());
            assertEquals(1, result.getInt(1));
        }
        assertTrue(first.isClosed());

        try (Connection second = factory.openConnection();
             PreparedStatement statement = second.prepareStatement("SELECT current_database()");
             ResultSet result = statement.executeQuery()) {
            assertNotSame(first, second);
            assertTrue(result.next());
            assertEquals(config.getDatabaseName(), result.getString(1));
        }
    }
}
