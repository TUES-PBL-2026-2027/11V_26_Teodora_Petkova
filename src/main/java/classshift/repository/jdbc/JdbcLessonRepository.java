package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.Lesson;
import classshift.model.Period;
import classshift.model.Room;
import classshift.model.SchoolClass;
import classshift.model.Subject;
import classshift.model.Teacher;
import classshift.repository.LessonRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcLessonRepository implements LessonRepository {
    private static final String SELECT = """
            SELECT l.id, l.day_of_week, l.teacher_id, t.name AS teacher_name,
                   l.subject_id, s.name AS subject_name, l.school_class_id, c.name AS class_name,
                   l.room_id, r.name AS room_name, p.period_number
            FROM lessons l
            JOIN teachers t ON t.id = l.teacher_id
            JOIN subjects s ON s.id = l.subject_id
            JOIN school_classes c ON c.id = l.school_class_id
            JOIN rooms r ON r.id = l.room_id
            LEFT JOIN lesson_periods p ON p.lesson_id = l.id
            """;
    private static final String ORDER = " ORDER BY l.id, p.period_number";
    private final ConnectionFactory connections;

    public JdbcLessonRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Lesson lesson) {
        Objects.requireNonNull(lesson, "lesson");
        try (Connection connection = connections.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!alreadyReferenced(connection, lesson)) {
                    writeLesson(connection, lesson);
                }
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
            throw new DatabaseException("Could not save lesson.", failure);
        }
    }

    private boolean alreadyReferenced(Connection connection, Lesson lesson) throws SQLException {
        // Keep new proposal changes from being inserted between the check and the period replacement.
        try (PreparedStatement lock = connection.prepareStatement("LOCK TABLE proposal_changes IN SHARE MODE")) {
            lock.execute();
        }
        String sql = SELECT + " WHERE l.id = ? AND EXISTS "
                + "(SELECT 1 FROM proposal_changes WHERE original_lesson_id = l.id)" + ORDER;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, lesson.getId());
            List<Lesson> referenced = readLessons(statement);
            if (referenced.isEmpty()) {
                return false;
            }
            // Lesson.equals compares only IDs.
            Lesson stored = referenced.getFirst();
            if (stored.getDayOfWeek() != lesson.getDayOfWeek()
                    || !stored.getTeacher().equals(lesson.getTeacher())
                    || !stored.getSubject().equals(lesson.getSubject())
                    || !stored.getSchoolClass().equals(lesson.getSchoolClass())
                    || !stored.getRoom().equals(lesson.getRoom())
                    || !stored.getPeriods().equals(lesson.getPeriods())) {
                throw new IllegalStateException("Cannot modify a lesson referenced by a proposal: " + lesson.getId());
            }
            return true;
        }
    }

    private void writeLesson(Connection connection, Lesson lesson) throws SQLException {
        String sql = """
                INSERT INTO lessons (id, day_of_week, teacher_id, subject_id, school_class_id, room_id)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET day_of_week = EXCLUDED.day_of_week,
                    teacher_id = EXCLUDED.teacher_id, subject_id = EXCLUDED.subject_id,
                    school_class_id = EXCLUDED.school_class_id, room_id = EXCLUDED.room_id
                """;
        try (PreparedStatement parent = connection.prepareStatement(sql)) {
            parent.setString(1, lesson.getId());
            parent.setInt(2, lesson.getDayOfWeek().getValue());
            parent.setString(3, lesson.getTeacher().getId());
            parent.setString(4, lesson.getSubject().getId());
            parent.setString(5, lesson.getSchoolClass().getId());
            parent.setString(6, lesson.getRoom().getId());
            parent.executeUpdate();
        }
        String delete = "DELETE FROM lesson_periods WHERE lesson_id = ?";
        String insert = "INSERT INTO lesson_periods (lesson_id, period_number) VALUES (?, ?)";
        try (PreparedStatement clear = connection.prepareStatement(delete);
             PreparedStatement add = connection.prepareStatement(insert)) {
            clear.setString(1, lesson.getId());
            clear.executeUpdate();
            add.setString(1, lesson.getId());
            for (Period period : lesson.getPeriods()) {
                add.setInt(2, period.getNumber());
                add.executeUpdate();
            }
        }
    }

    @Override
    public Lesson findById(String id) {
        List<Lesson> matches = query(" WHERE l.id = ?", id);
        return matches.isEmpty() ? null : matches.getFirst();
    }

    @Override
    public List<Lesson> findAll() {
        return query("", null);
    }

    @Override
    public List<Lesson> findByDayOfWeek(DayOfWeek day) {
        return query(" WHERE l.day_of_week = ?", day == null ? null : day.getValue());
    }

    @Override
    public List<Lesson> findByTeacher(Teacher teacher) {
        return query(" WHERE l.teacher_id = ?", teacher == null ? null : teacher.getId());
    }

    @Override
    public List<Lesson> findBySchoolClass(SchoolClass schoolClass) {
        return query(" WHERE l.school_class_id = ?", schoolClass == null ? null : schoolClass.getId());
    }

    @Override
    public List<Lesson> findByRoom(Room room) {
        return query(" WHERE l.room_id = ?", room == null ? null : room.getId());
    }

    private List<Lesson> query(String filter, Object value) {
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT + filter + ORDER)) {
            if (!filter.isEmpty()) {
                statement.setObject(1, value);
            }
            return readLessons(statement);
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load lessons.", failure);
        }
    }

    private List<Lesson> readLessons(PreparedStatement statement) throws SQLException {
        List<Lesson> results = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery()) {
            boolean hasRow = rows.next();
            while (hasRow) {
                String id = rows.getString("id");
                Teacher teacher = new Teacher(rows.getString("teacher_id"), rows.getString("teacher_name"));
                DayOfWeek day = DayOfWeek.of(rows.getInt("day_of_week"));
                Subject subject = new Subject(rows.getString("subject_id"), rows.getString("subject_name"));
                SchoolClass schoolClass = new SchoolClass(rows.getString("school_class_id"), rows.getString("class_name"));
                Room room = new Room(rows.getString("room_id"), rows.getString("room_name"));
                List<Period> periods = new ArrayList<>();
                do {
                    int number = rows.getInt("period_number");
                    if (rows.wasNull()) {
                        throw new SQLException("Missing periods for lesson " + id);
                    }
                    periods.add(new Period(number));
                    hasRow = rows.next();
                } while (hasRow && id.equals(rows.getString("id")));
                results.add(new Lesson(id, day, teacher, subject, schoolClass, room, periods));
            }
        }
        return results;
    }
}
