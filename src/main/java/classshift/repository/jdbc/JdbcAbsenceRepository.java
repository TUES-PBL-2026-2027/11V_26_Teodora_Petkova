package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.Absence;
import classshift.model.Period;
import classshift.model.Teacher;
import classshift.repository.AbsenceRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcAbsenceRepository implements AbsenceRepository {
    private static final String SELECT = """
            SELECT a.id, a.absence_date, a.teacher_id, t.name AS teacher_name, p.period_number
            FROM absences a
            JOIN teachers t ON t.id = a.teacher_id
            LEFT JOIN absence_periods p ON p.absence_id = a.id
            """;
    private static final String ORDER = " ORDER BY a.id, p.period_number";
    private final ConnectionFactory connections;

    public JdbcAbsenceRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Absence absence) {
        Objects.requireNonNull(absence, "absence");
        try (Connection connection = connections.openConnection()) {
            connection.setAutoCommit(false);
            try {
                writeAbsence(connection, absence);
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
            throw new DatabaseException("Could not save absence.", failure);
        }
    }

    private void writeAbsence(Connection connection, Absence absence) throws SQLException {
        String sql = """
                INSERT INTO absences (id, teacher_id, absence_date) VALUES (?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET teacher_id = EXCLUDED.teacher_id,
                    absence_date = EXCLUDED.absence_date
                """;
        try (PreparedStatement parent = connection.prepareStatement(sql)) {
            parent.setString(1, absence.getId());
            parent.setString(2, absence.getTeacher().getId());
            parent.setObject(3, absence.getDate());
            parent.executeUpdate();
        }
        String delete = "DELETE FROM absence_periods WHERE absence_id = ?";
        String insert = "INSERT INTO absence_periods (absence_id, period_number) VALUES (?, ?)";
        try (PreparedStatement clear = connection.prepareStatement(delete);
             PreparedStatement add = connection.prepareStatement(insert)) {
            clear.setString(1, absence.getId());
            clear.executeUpdate();
            add.setString(1, absence.getId());
            for (Period period : absence.getPeriods()) {
                add.setInt(2, period.getNumber());
                add.executeUpdate();
            }
        }
    }

    @Override
    public Absence findById(String id) {
        List<Absence> matches = query(" WHERE a.id = ?", id);
        return matches.isEmpty() ? null : matches.getFirst();
    }

    @Override
    public List<Absence> findAll() {
        return query("", null);
    }

    @Override
    public List<Absence> findByDate(LocalDate date) {
        return query(" WHERE a.absence_date = ?", date);
    }

    @Override
    public List<Absence> findByTeacher(Teacher teacher) {
        return query(" WHERE a.teacher_id = ?", teacher == null ? null : teacher.getId());
    }

    private List<Absence> query(String filter, Object value) {
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT + filter + ORDER)) {
            if (!filter.isEmpty()) {
                statement.setObject(1, value);
            }
            return readAbsences(statement);
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load absences.", failure);
        }
    }

    private List<Absence> readAbsences(PreparedStatement statement) throws SQLException {
        List<Absence> results = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery()) {
            boolean hasRow = rows.next();
            while (hasRow) {
                String id = rows.getString("id");
                Teacher teacher = new Teacher(rows.getString("teacher_id"), rows.getString("teacher_name"));
                LocalDate date = rows.getObject("absence_date", LocalDate.class);
                List<Period> periods = new ArrayList<>();
                do {
                    int number = rows.getInt("period_number");
                    if (rows.wasNull()) {
                        throw new SQLException("Missing periods for absence " + id);
                    }
                    periods.add(new Period(number));
                    hasRow = rows.next();
                } while (hasRow && id.equals(rows.getString("id")));
                results.add(new Absence(id, teacher, date, periods));
            }
        }
        return results;
    }
}
