package classshift.repository.jdbc;

import classshift.database.DatabaseException;
import classshift.model.Period;
import classshift.model.Teacher;
import classshift.model.TeacherAvailability;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcTeacherAvailabilityRepositoryIT {
    private final IsolatedPostgresSchema database = new IsolatedPostgresSchema();
    private final JdbcTeacherAvailabilityRepository hours = new JdbcTeacherAvailabilityRepository(database);
    private final Teacher maria = new Teacher("T1", "Мария Иванова");
    private final Teacher ivan = new Teacher("T2", "Иван Петров");
    private final List<Period> original = List.of(new Period(1), new Period(4), new Period(8));
    private final TeacherAvailability monday = new TeacherAvailability(maria, DayOfWeek.MONDAY, original);

    @BeforeEach
    void setUp() throws SQLException, IOException {
        database.initialize();
        JdbcTeacherRepository teachers = new JdbcTeacherRepository(database);
        teachers.save(maria);
        teachers.save(ivan);
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    @Test
    void missingEmptyAndConfiguredDaysRemainDistinct() {
        assertTrue(hours.findAll().isEmpty());
        assertTrue(hours.findByTeacher(maria).isEmpty());
        hours.save(monday);
        hours.save(new TeacherAvailability(maria, DayOfWeek.FRIDAY, List.of()));
        JdbcTeacherAvailabilityRepository reader = new JdbcTeacherAvailabilityRepository(database);
        assertNull(reader.findByTeacherAndDayOfWeek(maria, DayOfWeek.TUESDAY));
        assertTrue(reader.findByTeacherAndDayOfWeek(maria, DayOfWeek.FRIDAY).getAvailablePeriods().isEmpty());
        TeacherAvailability loaded = reader.findByTeacherAndDayOfWeek(new Teacher("T1", "Old name"), DayOfWeek.MONDAY);
        assertEquals(maria.getId(), loaded.getTeacher().getId());
        assertEquals(maria.getName(), loaded.getTeacher().getName());
        assertEquals(DayOfWeek.MONDAY, loaded.getDayOfWeek());
        assertEquals(original, loaded.getAvailablePeriods());
        assertEquals(2, reader.findByTeacher(maria).size());
        assertTrue(reader.findAll().getLast().getAvailablePeriods().isEmpty());
    }

    @Test
    void replacementAffectsOnlyOneTeacherAndWeekday() {
        TeacherAvailability friday = new TeacherAvailability(maria, DayOfWeek.FRIDAY, List.of(new Period(5)));
        TeacherAvailability other = new TeacherAvailability(ivan, DayOfWeek.MONDAY, List.of(new Period(7)));
        hours.save(other);
        hours.save(friday);
        hours.save(monday);
        List<Period> replacement = List.of(new Period(2), new Period(4));
        hours.save(new TeacherAvailability(maria, DayOfWeek.MONDAY, replacement));

        List<TeacherAvailability> all = hours.findAll();
        assertEquals(List.of(monday, friday, other), all);
        assertEquals(replacement, all.get(0).getAvailablePeriods());
        assertEquals(friday.getAvailablePeriods(), all.get(1).getAvailablePeriods());
        assertEquals(other.getAvailablePeriods(), all.get(2).getAvailablePeriods());
        assertEquals(List.of(monday, friday), hours.findByTeacher(maria));
        assertEquals(List.of(other), hours.findByTeacher(ivan));
    }

    @Test
    void replacingWithEmptyPeriodsKeepsParentAndAllowsReconfiguration() {
        hours.save(monday);
        hours.save(new TeacherAvailability(maria, DayOfWeek.MONDAY, List.of()));
        JdbcTeacherAvailabilityRepository reader = new JdbcTeacherAvailabilityRepository(database);
        TeacherAvailability empty = reader.findByTeacherAndDayOfWeek(maria, DayOfWeek.MONDAY);
        assertNotNull(empty);
        assertTrue(empty.getAvailablePeriods().isEmpty());
        assertEquals(1, reader.findAll().size());
        hours.save(monday);
        assertEquals(original, reader.findByTeacherAndDayOfWeek(maria, DayOfWeek.MONDAY).getAvailablePeriods());
    }

    // Only this test schema rejects period 6. The first replacement period (2) succeeds first.
    private void failSecondPeriod() throws SQLException {
        String sql = "ALTER TABLE teacher_availability_periods ADD CONSTRAINT test_reject_six "
                + "CHECK (period_number <> 6)";
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
    }

    private void assertWriteFailure(TeacherAvailability entry, String state) {
        try {
            hours.save(entry);
            fail("Expected database write to fail");
        } catch (DatabaseException expected) {
            SQLException cause = assertInstanceOf(SQLException.class, expected.getCause());
            assertEquals(state, cause.getSQLState());
        }
    }

    @Test
    void failedReplacementRestoresAllOldPeriodsIncludingDeletedRows() throws SQLException {
        hours.save(monday);
        failSecondPeriod();
        assertWriteFailure(new TeacherAvailability(maria, DayOfWeek.MONDAY,
                List.of(new Period(2), new Period(6))), "23514");
        JdbcTeacherAvailabilityRepository reader = new JdbcTeacherAvailabilityRepository(database);
        assertEquals(original, reader.findByTeacherAndDayOfWeek(maria, DayOfWeek.MONDAY).getAvailablePeriods());
        assertEquals(1, reader.findAll().size());
    }

    @Test
    void failedInitialWriteRollsBackNewParentAndPeriods() throws SQLException {
        failSecondPeriod();
        assertWriteFailure(new TeacherAvailability(ivan, DayOfWeek.FRIDAY,
                List.of(new Period(2), new Period(6))), "23514");
        assertNull(hours.findByTeacherAndDayOfWeek(ivan, DayOfWeek.FRIDAY));
        assertTrue(hours.findAll().isEmpty());
    }

    @Test
    void missingTeacherCannotCreateAvailability() {
        assertWriteFailure(new TeacherAvailability(new Teacher("T3", "Missing"), DayOfWeek.MONDAY, original), "23503");
        assertTrue(hours.findAll().isEmpty());
    }

    @Test
    void rejectsNullEntry() {
        try {
            hours.save(null);
            fail("Expected null to be rejected");
        } catch (NullPointerException expected) {
            assertTrue(hours.findAll().isEmpty());
        }
    }
}
