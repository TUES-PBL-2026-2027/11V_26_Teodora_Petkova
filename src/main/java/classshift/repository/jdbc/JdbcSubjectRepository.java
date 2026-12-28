package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.Subject;
import classshift.repository.SubjectRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcSubjectRepository implements SubjectRepository {
    private final ConnectionFactory connections;

    public JdbcSubjectRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Subject subject) {
        Objects.requireNonNull(subject, "subject");
        String sql = "INSERT INTO subjects (id, name) VALUES (?, ?) "
                + "ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, subject.getId());
            statement.setString(2, subject.getName());
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save subject.", failure);
        }
    }

    @Override
    public Subject findById(String id) {
        String sql = "SELECT id, name FROM subjects WHERE id = ?";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? readSubject(rows) : null;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load subject.", failure);
        }
    }

    @Override
    public List<Subject> findAll() {
        String sql = "SELECT id, name FROM subjects ORDER BY id";
        List<Subject> result = new ArrayList<>();
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                result.add(readSubject(rows));
            }
            return result;
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list subjects.", failure);
        }
    }

    private Subject readSubject(ResultSet rows) throws SQLException {
        return new Subject(rows.getString("id"), rows.getString("name"));
    }
}
