package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.Teacher;
import classshift.repository.TeacherRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcTeacherRepository implements TeacherRepository {
    private final ConnectionFactory connections;

    public JdbcTeacherRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Teacher teacher) {
        Objects.requireNonNull(teacher, "teacher");
        String sql = "INSERT INTO teachers (id, name) VALUES (?, ?) "
                + "ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teacher.getId());
            statement.setString(2, teacher.getName());
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save teacher.", failure);
        }
    }

    @Override
    public Teacher findById(String id) {
        String sql = "SELECT id, name FROM teachers WHERE id = ?";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? readTeacher(rows) : null;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load teacher.", failure);
        }
    }

    @Override
    public List<Teacher> findAll() {
        String sql = "SELECT id, name FROM teachers ORDER BY id";
        List<Teacher> result = new ArrayList<>();
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                result.add(readTeacher(rows));
            }
            return result;
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list teachers.", failure);
        }
    }

    private Teacher readTeacher(ResultSet rows) throws SQLException {
        return new Teacher(rows.getString("id"), rows.getString("name"));
    }
}
