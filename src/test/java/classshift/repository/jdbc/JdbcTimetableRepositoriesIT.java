package classshift.repository.jdbc;

import classshift.database.DatabaseException;
import classshift.model.Absence;
import classshift.model.Lesson;
import classshift.model.Period;
import classshift.model.Room;
import classshift.model.SchoolClass;
import classshift.model.Subject;
import classshift.model.Teacher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcTimetableRepositoriesIT {
    private final PostgresTestSchema database = new PostgresTestSchema();
    private final JdbcLessonRepository lessons = new JdbcLessonRepository(database);
    private final JdbcAbsenceRepository absences = new JdbcAbsenceRepository(database);
    private final Teacher teacher = new Teacher("T1", "Иван Петров");
    private final Teacher other = new Teacher("T2", "Анна Иванова");
    private final Room room = new Room("R1", "101");
    private final SchoolClass group = new SchoolClass("C1", "11А");
    private final Subject subject = new Subject("S1", "Математика");
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final List<Period> block = List.of(new Period(2), new Period(3));
    private final List<Period> gaps = List.of(new Period(1), new Period(4), new Period(8));
    private final Lesson lesson = new Lesson("L1", DayOfWeek.MONDAY, teacher, subject, group, room, block);
    private final Absence absence = new Absence("A1", teacher, monday, gaps);

    @BeforeEach
    void setUp() throws SQLException, IOException {
        database.initialize();
        JdbcTeacherRepository teachers = new JdbcTeacherRepository(database);
        teachers.save(teacher);
        teachers.save(other);
        new JdbcSchoolClassRepository(database).save(group);
        new JdbcRoomRepository(database).save(room);
        new JdbcSubjectRepository(database).save(subject);
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = database.openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @Test
    void missingRecordsAndEmptyQueries() {
        assertNull(lessons.findById("unknown"));
        assertTrue(lessons.findAll().isEmpty());
        assertNull(absences.findById("unknown"));
        assertTrue(absences.findAll().isEmpty());
        try {
            lessons.save(null);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            assertNotNull(expected.getMessage());
        }
        try {
            absences.save(null);
            fail("Expected NullPointerException");
        } catch (NullPointerException expected) {
            assertNotNull(expected.getMessage());
        }
    }

    @Test
    void reconstructsDoubleLessonAndReplacesItWithSinglePeriod() {
        lessons.save(lesson);
        Lesson loaded = new JdbcLessonRepository(database).findById("L1");
        assertEquals("L1", loaded.getId());
        assertEquals(DayOfWeek.MONDAY, loaded.getDayOfWeek());
        assertEquals(block, loaded.getPeriods());
        assertEquals(teacher.getName(), loaded.getTeacher().getName());
        assertEquals(subject.getName(), loaded.getSubject().getName());
        assertEquals(room.getName(), loaded.getRoom().getName());
        assertEquals(group.getName(), loaded.getSchoolClass().getName());

        lessons.save(new Lesson("L1", DayOfWeek.FRIDAY, other, subject, group, room, List.of(new Period(7))));
        assertTrue(lessons.findByDayOfWeek(DayOfWeek.MONDAY).isEmpty());
        assertEquals(1, lessons.findAll().size());
        Lesson updated = lessons.findById("L1");
        assertEquals(DayOfWeek.FRIDAY, updated.getDayOfWeek());
        assertEquals(other, updated.getTeacher());
        assertEquals(List.of(new Period(7)), updated.getPeriods());
    }

    @Test
    void loadsDemoTimetableAndFiltersJoinedLessons() throws IOException, SQLException {
        // Redirect the seed's explicit public targets to this connection's isolated schema.
        String seed = Files.readString(Path.of("database/seed/demo_data.sql"));
        String isolatedSeed = seed.replace("public.%I", "%I");
        assertFalse(isolatedSeed.contains("public."));
        execute(isolatedSeed);
        List<Lesson> all = lessons.findAll();
        assertEquals(45, all.size());
        int periods = 0;
        for (Lesson entry : all) {
            periods += entry.getPeriods().size();
        }
        assertEquals(60, periods);
        Lesson math = lessons.findById("DEMO_11A_1_MATH");
        assertEquals(List.of(new Period(3), new Period(4)), math.getPeriods());
        assertEquals("Борис Велев", math.getTeacher().getName());
        assertEquals("202", math.getRoom().getName());
        assertEquals(8, lessons.findByDayOfWeek(DayOfWeek.MONDAY).size());
        assertEquals(23, lessons.findBySchoolClass(math.getSchoolClass()).size());
        assertEquals(7, lessons.findByTeacher(math.getTeacher()).size());
        assertEquals(7, lessons.findByRoom(math.getRoom()).size());
        assertTrue(lessons.findByTeacher(other).isEmpty());
    }

    @Test
    void filtersAndReplacesDatedAbsencesWithGaps() {
        absences.save(absence);
        Absence second = new Absence("A2", other, monday.plusDays(1), block);
        absences.save(second);
        JdbcAbsenceRepository reader = new JdbcAbsenceRepository(database);
        assertEquals(List.of(absence, second), reader.findAll());
        assertEquals(List.of(absence), reader.findByTeacher(teacher));
        assertEquals(List.of(second), reader.findByDate(second.getDate()));
        Absence loaded = reader.findById("A1");
        assertEquals(teacher.getName(), loaded.getTeacher().getName());
        assertEquals(monday, loaded.getDate());
        assertEquals(gaps, loaded.getPeriods());

        absences.save(new Absence("A1", other, monday.plusDays(2), block));
        assertTrue(reader.findByDate(monday).isEmpty());
        assertTrue(reader.findByTeacher(teacher).isEmpty());
        assertEquals(2, reader.findByTeacher(other).size());
        assertEquals(block, reader.findById("A1").getPeriods());
        assertEquals(monday.plusDays(2), reader.findById("A1").getDate());
    }

    @Test
    void foreignKeyFailuresPreserveSqlStateAndLeaveNoParents() {
        Teacher missing = new Teacher("T3", "Unknown");
        Lesson invalid = new Lesson("L1", DayOfWeek.MONDAY, missing, subject, group, room, block);
        assertWriteFailure(invalid, "23503");
        assertWriteFailure(new Absence("A1", missing, monday, gaps), "23503");
        assertNull(lessons.findById("L1"));
        assertNull(absences.findById("A1"));
    }

    @Test
    void failedLessonPeriodRollsBackInsertAndReplacement() throws SQLException {
        execute("ALTER TABLE lesson_periods ADD CHECK (period_number <> 6)");
        List<Period> rejected = List.of(new Period(5), new Period(6));
        Lesson replacement = new Lesson("L1", DayOfWeek.THURSDAY, other, subject, group, room, rejected);
        assertWriteFailure(replacement, "23514");
        assertNull(lessons.findById("L1"));
        lessons.save(lesson);
        assertWriteFailure(replacement, "23514");
        Lesson restored = lessons.findById("L1");
        assertEquals(teacher, restored.getTeacher());
        assertEquals(DayOfWeek.MONDAY, restored.getDayOfWeek());
        assertEquals(block, restored.getPeriods());
    }

    @Test
    void failedAbsencePeriodRollsBackInsertAndReplacement() throws SQLException {
        execute("ALTER TABLE absence_periods ADD CHECK (period_number <> 3)");
        Absence replacement = new Absence("A1", other, monday.plusDays(1), block);
        assertWriteFailure(replacement, "23514");
        assertNull(absences.findById("A1"));
        absences.save(absence);
        assertWriteFailure(replacement, "23514");
        Absence restored = absences.findById("A1");
        assertEquals(teacher, restored.getTeacher());
        assertEquals(monday, restored.getDate());
        assertEquals(gaps, restored.getPeriods());
    }

    @Test
    void referencedLessonAllowsOnlyUnchangedSave() throws SQLException {
        lessons.save(lesson);
        execute("INSERT INTO proposals (id, creation_date, status) VALUES ('P1', '2027-01-10', 'PENDING')");
        execute("""
                INSERT INTO proposal_changes
                    (proposal_id, position, original_lesson_id, original_date, priority, change_type)
                VALUES ('P1', 0, 'L1', '2027-01-11', 'OPTIONAL', 'CANCEL')
                """);
        lessons.save(lesson);
        Lesson moved = new Lesson("L1", DayOfWeek.MONDAY, teacher, subject, group, room, List.of(new Period(2)));
        Lesson reassigned = new Lesson("L1", DayOfWeek.MONDAY, other, subject, group, room, block);
        try {
            lessons.save(moved);
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertNotNull(expected.getMessage());
        }
        try {
            lessons.save(reassigned);
            fail("Expected IllegalStateException");
        } catch (IllegalStateException expected) {
            assertNotNull(expected.getMessage());
        }
        assertEquals(block, lessons.findById("L1").getPeriods());
        assertEquals(teacher, lessons.findById("L1").getTeacher());
    }

    @Test
    void rejectsMissingAndNonConsecutiveStoredPeriods() throws SQLException {
        lessons.save(lesson);
        absences.save(absence);
        execute("UPDATE lesson_periods SET period_number = 5 WHERE lesson_id = 'L1' AND period_number = 3");
        assertThrows(IllegalArgumentException.class, lessons::findAll);
        execute("DELETE FROM lesson_periods WHERE lesson_id = 'L1'");
        execute("DELETE FROM absence_periods WHERE absence_id = 'A1'");
        assertThrows(DatabaseException.class, lessons::findAll);
        assertThrows(DatabaseException.class, absences::findAll);
    }

    private void assertWriteFailure(Lesson entry, String state) {
        try {
            lessons.save(entry);
            fail("Expected database write to fail");
        } catch (DatabaseException failure) {
            SQLException cause = assertInstanceOf(SQLException.class, failure.getCause());
            assertEquals(state, cause.getSQLState());
        }
    }

    private void assertWriteFailure(Absence entry, String state) {
        try {
            absences.save(entry);
            fail("Expected database write to fail");
        } catch (DatabaseException failure) {
            SQLException cause = assertInstanceOf(SQLException.class, failure.getCause());
            assertEquals(state, cause.getSQLState());
        }
    }
}
