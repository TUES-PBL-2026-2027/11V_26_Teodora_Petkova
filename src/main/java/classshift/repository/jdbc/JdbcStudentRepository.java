package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.SchoolClass;
import classshift.model.Student;
import classshift.repository.StudentRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcStudentRepository implements StudentRepository {
    private static final String SELECT = "SELECT s.school_email, s.school_class_id, c.name AS class_name "
            + "FROM students s JOIN school_classes c ON c.id = s.school_class_id";
    private final ConnectionFactory connections;

    public JdbcStudentRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Student student) {
        Objects.requireNonNull(student, "student");
        String sql = "INSERT INTO students (school_email, school_class_id) VALUES (?, ?) "
                + "ON CONFLICT (school_email) DO UPDATE SET school_class_id = EXCLUDED.school_class_id";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, student.getSchoolEmail());
            statement.setString(2, student.getSchoolClass().getId());
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save student.", failure);
        }
    }

    @Override
    public Student findByEmail(String email) {
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT + " WHERE s.school_email = ?")) {
            statement.setString(1, email);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? readStudent(rows) : null;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load student.", failure);
        }
    }

    @Override
    public List<Student> findBySchoolClass(SchoolClass schoolClass) {
        String sql = SELECT + " WHERE s.school_class_id = ? ORDER BY s.school_email";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, schoolClass.getId());
            return readStudents(statement);
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list students by school class.", failure);
        }
    }

    @Override
    public List<Student> findAll() {
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT + " ORDER BY s.school_email")) {
            return readStudents(statement);
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list students.", failure);
        }
    }

    private List<Student> readStudents(PreparedStatement statement) throws SQLException {
        List<Student> students = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                students.add(readStudent(rows));
            }
        }
        return students;
    }

    private Student readStudent(ResultSet rows) throws SQLException {
        SchoolClass schoolClass = new SchoolClass(rows.getString("school_class_id"), rows.getString("class_name"));
        return new Student(rows.getString("school_email"), schoolClass);
    }
}
