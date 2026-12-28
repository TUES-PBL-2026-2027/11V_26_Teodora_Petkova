package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.SchoolClass;
import classshift.repository.SchoolClassRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcSchoolClassRepository implements SchoolClassRepository {
    private final ConnectionFactory connections;

    public JdbcSchoolClassRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(SchoolClass schoolClass) {
        Objects.requireNonNull(schoolClass, "schoolClass");
        String sql = "INSERT INTO school_classes (id, name) VALUES (?, ?) "
                + "ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, schoolClass.getId());
            statement.setString(2, schoolClass.getName());
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save school class.", failure);
        }
    }

    @Override
    public SchoolClass findById(String id) {
        String sql = "SELECT id, name FROM school_classes WHERE id = ?";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? readSchoolClass(rows) : null;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load school class.", failure);
        }
    }

    @Override
    public List<SchoolClass> findAll() {
        String sql = "SELECT id, name FROM school_classes ORDER BY id";
        List<SchoolClass> result = new ArrayList<>();
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                result.add(readSchoolClass(rows));
            }
            return result;
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list school classes.", failure);
        }
    }

    private SchoolClass readSchoolClass(ResultSet rows) throws SQLException {
        return new SchoolClass(rows.getString("id"), rows.getString("name"));
    }
}
