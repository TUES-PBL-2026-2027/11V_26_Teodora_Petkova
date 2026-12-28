package classshift.repository;

import classshift.model.Period;
import classshift.model.Teacher;
import classshift.model.TeacherAvailability;
import classshift.repository.memory.InMemoryTeacherAvailabilityRepository;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TeacherAvailabilityRepositoryTest {
    private final TeacherAvailabilityRepository repository = new InMemoryTeacherAvailabilityRepository();
    private final Teacher teacher = new Teacher("T1", "Maria");
    private final TeacherAvailability monday = new TeacherAvailability(teacher, DayOfWeek.MONDAY,
            List.of(new Period(2), new Period(5)));

    @Test
    void replacesOnlyMatchingTeacherAndWeekday() {
        assertNull(repository.findByTeacherAndDayOfWeek(teacher, DayOfWeek.MONDAY));
        TeacherAvailability friday = new TeacherAvailability(teacher, DayOfWeek.FRIDAY, List.of(new Period(8)));
        TeacherAvailability other = new TeacherAvailability(new Teacher("T2", "Ivan"), DayOfWeek.MONDAY, List.of());
        repository.save(monday);
        repository.save(friday);
        repository.save(other);
        assertSame(monday, repository.findByTeacherAndDayOfWeek(teacher, DayOfWeek.MONDAY));
        TeacherAvailability replacement = new TeacherAvailability(new Teacher("T1", "M"), DayOfWeek.MONDAY, List.of());
        repository.save(replacement);
        assertSame(replacement, repository.findByTeacherAndDayOfWeek(teacher, DayOfWeek.MONDAY));
        assertEquals(List.of(replacement, friday), repository.findByTeacher(teacher));
        assertEquals(List.of(replacement, friday, other), repository.findAll());
    }

    @Test
    void queryListsAreIndependentAndNullIsRejected() {
        repository.save(monday);
        repository.findAll().clear();
        repository.findByTeacher(teacher).clear();
        try {
            repository.save(null);
            fail("Null entry accepted");
        } catch (NullPointerException expected) {
            assertEquals(List.of(monday), repository.findAll());
        }
    }
}
