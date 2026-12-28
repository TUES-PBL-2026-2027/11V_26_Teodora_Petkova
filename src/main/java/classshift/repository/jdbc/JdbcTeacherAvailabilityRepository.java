package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.Period;
import classshift.model.Teacher;
import classshift.model.TeacherAvailability;
import classshift.repository.TeacherAvailabilityRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcTeacherAvailabilityRepository implements TeacherAvailabilityRepository {
    private static final String SELECT = "SELECT a.teacher_id, t.name AS teacher_name, a.day_of_week, p.period_number "
            + "FROM teacher_availability a JOIN teachers t ON t.id = a.teacher_id "
            + "LEFT JOIN teacher_availability_periods p "
            + "ON p.teacher_id = a.teacher_id AND p.day_of_week = a.day_of_week";
    private static final String ORDER = " ORDER BY a.teacher_id, a.day_of_week, p.period_number";
    private final ConnectionFactory connections;

    public JdbcTeacherAvailabilityRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(TeacherAvailability availability) {
        Objects.requireNonNull(availability, "availability");
        try (Connection connection = connections.openConnection()) {
            connection.setAutoCommit(false);
            try {
                replacePeriods(connection, availability);
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save teacher availability.", failure);
        }
    }

    private void replacePeriods(Connection connection, TeacherAvailability availability) throws SQLException {
        String teacherId = availability.getTeacher().getId();
        int day = availability.getDayOfWeek().getValue();
        // Lock the parent on replacement so writes for one teacher and weekday serialize.
        String parent = "INSERT INTO teacher_availability (teacher_id, day_of_week) VALUES (?, ?) "
                + "ON CONFLICT (teacher_id, day_of_week) DO UPDATE SET day_of_week = EXCLUDED.day_of_week";
        String delete = "DELETE FROM teacher_availability_periods WHERE teacher_id = ? AND day_of_week = ?";
        String insert = "INSERT INTO teacher_availability_periods (teacher_id, day_of_week, period_number) "
                + "VALUES (?, ?, ?)";
        try (PreparedStatement saveDay = connection.prepareStatement(parent);
             PreparedStatement clearPeriods = connection.prepareStatement(delete);
             PreparedStatement addPeriod = connection.prepareStatement(insert)) {
            saveDay.setString(1, teacherId);
            saveDay.setInt(2, day);
            saveDay.executeUpdate();

            clearPeriods.setString(1, teacherId);
            clearPeriods.setInt(2, day);
            clearPeriods.executeUpdate();

            addPeriod.setString(1, teacherId);
            addPeriod.setInt(2, day);
            for (Period period : availability.getAvailablePeriods()) {
                addPeriod.setInt(3, period.getNumber());
                addPeriod.executeUpdate();
            }
        }
    }

    @Override
    public TeacherAvailability findByTeacherAndDayOfWeek(Teacher teacher, DayOfWeek day) {
        String sql = SELECT + " WHERE a.teacher_id = ? AND a.day_of_week = ?" + ORDER;
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teacher.getId());
            statement.setInt(2, day.getValue());
            List<TeacherAvailability> entries = readEntries(statement);
            return entries.isEmpty() ? null : entries.getFirst();
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load teacher availability.", failure);
        }
    }

    @Override
    public List<TeacherAvailability> findByTeacher(Teacher teacher) {
        String sql = SELECT + " WHERE a.teacher_id = ?" + ORDER;
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, teacher.getId());
            return readEntries(statement);
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list availability by teacher.", failure);
        }
    }

    @Override
    public List<TeacherAvailability> findAll() {
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT + ORDER)) {
            return readEntries(statement);
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list teacher availability.", failure);
        }
    }

    private List<TeacherAvailability> readEntries(PreparedStatement statement) throws SQLException {
        List<TeacherAvailability> entries = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery()) {
            boolean hasRow = rows.next();
            while (hasRow) {
                Teacher teacher = new Teacher(rows.getString("teacher_id"), rows.getString("teacher_name"));
                int day = rows.getInt("day_of_week");
                List<Period> periods = new ArrayList<>();
                do {
                    // A null period from the left join means an explicitly non-working day.
                    int number = rows.getInt("period_number");
                    if (!rows.wasNull()) {
                        periods.add(new Period(number));
                    }
                    hasRow = rows.next();
                } while (hasRow && teacher.getId().equals(rows.getString("teacher_id"))
                        && day == rows.getInt("day_of_week"));
                entries.add(new TeacherAvailability(teacher, DayOfWeek.of(day), periods));
            }
        }
        return entries;
    }
}
