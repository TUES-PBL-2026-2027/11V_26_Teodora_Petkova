package classshift.repository.jdbc;

import classshift.database.DatabaseException;
import classshift.model.Room;
import classshift.model.SchoolClass;
import classshift.model.Subject;
import classshift.model.Teacher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BasicJdbcRepositoriesIT {
    private final IsolatedPostgresSchema database = new IsolatedPostgresSchema();

    @BeforeEach
    void setUp() throws SQLException, IOException {
        database.initialize();
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    @Test
    void teacherSurvivesReopeningAndUpdatesById() {
        JdbcTeacherRepository writer = new JdbcTeacherRepository(database);
        assertTrue(writer.findAll().isEmpty());
        assertNull(writer.findById("missing"));
        Teacher original = new Teacher("T1", "Ана О'Нийл");
        writer.save(new Teacher("T2", "Борис"));
        writer.save(original);

        JdbcTeacherRepository reader = new JdbcTeacherRepository(database);
        Teacher loaded = reader.findById("T1");
        assertNotSame(original, loaded);
        assertEquals("T1", loaded.getId());
        assertEquals(original.getName(), loaded.getName());
        writer.save(new Teacher("T1", "Анна Георгиева"));
        assertEquals("Анна Георгиева", reader.findById("T1").getName());
        List<Teacher> all = reader.findAll();
        assertEquals(2, all.size());
        assertEquals("T1", all.getFirst().getId());
        assertEquals("Анна Георгиева", all.getFirst().getName());
        assertEquals("T2", all.getLast().getId());
        assertEquals("Борис", all.getLast().getName());
    }

    @Test
    void teacherRejectsNullBeforeWriting() {
        JdbcTeacherRepository repository = new JdbcTeacherRepository(database);
        try {
            repository.save(null);
            fail("Expected null to be rejected");
        } catch (NullPointerException expected) {
            assertTrue(repository.findAll().isEmpty());
        }
    }

    @Test
    void subjectSurvivesReopeningAndUpdatesById() {
        JdbcSubjectRepository writer = new JdbcSubjectRepository(database);
        assertTrue(writer.findAll().isEmpty());
        assertNull(writer.findById("missing"));
        Subject original = new Subject("S1", "Физика");
        writer.save(new Subject("S2", "Химия"));
        writer.save(original);

        JdbcSubjectRepository reader = new JdbcSubjectRepository(database);
        Subject loaded = reader.findById("S1");
        assertNotSame(original, loaded);
        assertEquals("S1", loaded.getId());
        assertEquals(original.getName(), loaded.getName());
        writer.save(new Subject("S1", "Приложна физика"));
        assertEquals("Приложна физика", reader.findById("S1").getName());
        List<Subject> all = reader.findAll();
        assertEquals(2, all.size());
        assertEquals("S1", all.getFirst().getId());
        assertEquals("Приложна физика", all.getFirst().getName());
        assertEquals("S2", all.getLast().getId());
        assertEquals("Химия", all.getLast().getName());
    }

    @Test
    void subjectRejectsNullBeforeWriting() {
        JdbcSubjectRepository repository = new JdbcSubjectRepository(database);
        try {
            repository.save(null);
            fail("Expected null to be rejected");
        } catch (NullPointerException expected) {
            assertTrue(repository.findAll().isEmpty());
        }
    }

    @Test
    void schoolClassSurvivesReopeningAndUpdatesById() {
        JdbcSchoolClassRepository writer = new JdbcSchoolClassRepository(database);
        assertTrue(writer.findAll().isEmpty());
        assertNull(writer.findById("missing"));
        SchoolClass original = new SchoolClass("C1", "11А");
        writer.save(new SchoolClass("C2", "11Б"));
        writer.save(original);

        JdbcSchoolClassRepository reader = new JdbcSchoolClassRepository(database);
        SchoolClass loaded = reader.findById("C1");
        assertNotSame(original, loaded);
        assertEquals("C1", loaded.getId());
        assertEquals(original.getName(), loaded.getName());
        writer.save(new SchoolClass("C1", "12А"));
        assertEquals("12А", reader.findById("C1").getName());
        List<SchoolClass> all = reader.findAll();
        assertEquals(2, all.size());
        assertEquals("C1", all.getFirst().getId());
        assertEquals("12А", all.getFirst().getName());
        assertEquals("C2", all.getLast().getId());
        assertEquals("11Б", all.getLast().getName());
    }

    @Test
    void schoolClassRejectsNullBeforeWriting() {
        JdbcSchoolClassRepository repository = new JdbcSchoolClassRepository(database);
        try {
            repository.save(null);
            fail("Expected null to be rejected");
        } catch (NullPointerException expected) {
            assertTrue(repository.findAll().isEmpty());
        }
    }

    @Test
    void roomSurvivesReopeningAndUpdatesById() {
        JdbcRoomRepository writer = new JdbcRoomRepository(database);
        assertTrue(writer.findAll().isEmpty());
        assertNull(writer.findById("missing"));
        Room original = new Room("R1", "Кабинет 101");
        writer.save(new Room("R2", "Кабинет 102"));
        writer.save(original);

        JdbcRoomRepository reader = new JdbcRoomRepository(database);
        Room loaded = reader.findById("R1");
        assertNotSame(original, loaded);
        assertEquals("R1", loaded.getId());
        assertEquals(original.getName(), loaded.getName());
        writer.save(new Room("R1", "Лаборатория 1"));
        assertEquals("Лаборатория 1", reader.findById("R1").getName());
        List<Room> all = reader.findAll();
        assertEquals(2, all.size());
        assertEquals("R1", all.getFirst().getId());
        assertEquals("Лаборатория 1", all.getFirst().getName());
        assertEquals("R2", all.getLast().getId());
        assertEquals("Кабинет 102", all.getLast().getName());
    }

    @Test
    void roomRejectsNullBeforeWriting() {
        JdbcRoomRepository repository = new JdbcRoomRepository(database);
        try {
            repository.save(null);
            fail("Expected null to be rejected");
        } catch (NullPointerException expected) {
            assertTrue(repository.findAll().isEmpty());
        }
    }

    @Test
    void databaseFailureRetainsCauseAndLeavesExistingRowIntact() {
        JdbcTeacherRepository teachers = new JdbcTeacherRepository(database);
        teachers.save(new Teacher("T1", "Original"));
        try {
            // PostgreSQL TEXT cannot contain a zero byte.
            teachers.save(new Teacher("T1", "Invalid" + (char) 0 + "name"));
            fail("Expected the database to reject the update");
        } catch (DatabaseException expected) {
            assertInstanceOf(SQLException.class, expected.getCause());
        }
        assertEquals("Original", teachers.findById("T1").getName());
    }
}
