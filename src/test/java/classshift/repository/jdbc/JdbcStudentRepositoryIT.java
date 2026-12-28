package classshift.repository.jdbc;

import classshift.database.DatabaseException;
import classshift.model.SchoolClass;
import classshift.model.Student;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JdbcStudentRepositoryIT {
    private final IsolatedPostgresSchema database = new IsolatedPostgresSchema();
    private final JdbcStudentRepository students = new JdbcStudentRepository(database);
    private final SchoolClass first = new SchoolClass("C1", "11А");
    private final SchoolClass second = new SchoolClass("C2", "11Б");
    private final Student ana = new Student("Ana@example.invalid", first);

    @BeforeEach
    void setUp() throws SQLException, IOException {
        database.initialize();
        JdbcSchoolClassRepository classes = new JdbcSchoolClassRepository(database);
        classes.save(first);
        classes.save(second);
    }

    @AfterEach
    void tearDown() throws SQLException {
        database.close();
    }

    @Test
    void lookupPreservesExactEmailAndReconstructsStoredClass() {
        assertTrue(students.findAll().isEmpty());
        students.save(ana);
        JdbcStudentRepository reader = new JdbcStudentRepository(database);
        Student loaded = reader.findByEmail(ana.getSchoolEmail());
        assertNotSame(ana, loaded);
        assertEquals(ana.getSchoolEmail(), loaded.getSchoolEmail());
        assertEquals(first.getId(), loaded.getSchoolClass().getId());
        assertEquals(first.getName(), loaded.getSchoolClass().getName());
        assertNull(reader.findByEmail("ana@example.invalid"));
        assertNull(reader.findByEmail(" Ana@example.invalid"));
        assertNull(reader.findByEmail("missing@example.invalid"));
        Student lower = new Student("ana@example.invalid", second);
        students.save(lower);
        assertEquals(2, reader.findAll().size());
        assertEquals(second, reader.findByEmail(lower.getSchoolEmail()).getSchoolClass());
        assertEquals(first, reader.findByEmail(ana.getSchoolEmail()).getSchoolClass());
    }

    @Test
    void sameEmailUpdatesClassAndClassQueriesFollowTransfer() {
        Student emil = new Student("Emil@example.invalid", first);
        students.save(emil);
        students.save(ana);
        assertEquals(List.of(ana, emil), students.findBySchoolClass(first));
        assertTrue(students.findBySchoolClass(second).isEmpty());

        students.save(new Student(ana.getSchoolEmail(), second));
        assertEquals(List.of(emil), students.findBySchoolClass(first));
        List<Student> transferred = students.findBySchoolClass(new SchoolClass("C2", "Old name"));
        assertEquals(1, transferred.size());
        assertEquals(ana.getSchoolEmail(), transferred.getFirst().getSchoolEmail());
        assertEquals(second.getName(), transferred.getFirst().getSchoolClass().getName());
        assertEquals(List.of(ana, emil), students.findAll());
        assertEquals(second, students.findAll().getFirst().getSchoolClass());
    }

    @Test
    void plainDuplicateInsertIsRejectedByPostgres() throws SQLException {
        students.save(ana);
        String sql = "INSERT INTO students (school_email, school_class_id) VALUES (?, ?)";
        try (Connection connection = database.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, ana.getSchoolEmail());
            statement.setString(2, second.getId());
            try {
                statement.executeUpdate();
                fail("Duplicate school email accepted");
            } catch (SQLException expected) {
                assertEquals("23505", expected.getSQLState());
            }
        }
        assertEquals(first, students.findByEmail(ana.getSchoolEmail()).getSchoolClass());
    }

    @Test
    void unknownClassCannotReplaceExistingAssignment() {
        students.save(ana);
        try {
            students.save(new Student(ana.getSchoolEmail(), new SchoolClass("Missing", "12А")));
            fail("Missing school class accepted");
        } catch (DatabaseException expected) {
            SQLException cause = assertInstanceOf(SQLException.class, expected.getCause());
            assertEquals("23503", cause.getSQLState());
        }
        assertEquals(first, students.findByEmail(ana.getSchoolEmail()).getSchoolClass());
    }

    @Test
    void rejectsNullStudent() {
        try {
            students.save(null);
            fail("Expected null to be rejected");
        } catch (NullPointerException expected) {
            assertTrue(students.findAll().isEmpty());
        }
    }
}
