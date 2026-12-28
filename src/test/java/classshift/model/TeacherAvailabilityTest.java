package classshift.model;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TeacherAvailabilityTest {
    private final Teacher teacher = new Teacher("T1", "Maria");
    private final Period first = new Period(1);
    private final Period last = new Period(8);

    @Test
    void nonConsecutivePeriodsAreSortedAndDefensivelyCopied() {
        List<Period> periods = new ArrayList<>(List.of(last, first));
        TeacherAvailability entry = new TeacherAvailability(teacher, DayOfWeek.FRIDAY, periods);
        periods.clear();
        assertSame(teacher, entry.getTeacher());
        assertEquals(DayOfWeek.FRIDAY, entry.getDayOfWeek());
        assertEquals(List.of(first, last), entry.getAvailablePeriods());
        try {
            entry.getAvailablePeriods().clear();
            fail("Working periods must be immutable");
        } catch (UnsupportedOperationException expected) {
            assertEquals(2, entry.getAvailablePeriods().size());
        }
    }

    @Test
    void emptyListRepresentsNonWorkingDay() {
        TeacherAvailability entry = new TeacherAvailability(teacher, DayOfWeek.MONDAY, List.of());
        assertTrue(entry.getAvailablePeriods().isEmpty());
    }

    @Test
    void identityUsesTeacherIdAndWeekdayOnly() {
        TeacherAvailability entry = new TeacherAvailability(teacher, DayOfWeek.MONDAY, List.of(first));
        TeacherAvailability updated = new TeacherAvailability(new Teacher("T1", "M"), DayOfWeek.MONDAY, List.of());
        assertEquals(entry, updated);
        assertEquals(entry.hashCode(), updated.hashCode());
        assertNotEquals(entry, new TeacherAvailability(teacher, DayOfWeek.TUESDAY, List.of(first)));
        assertNotEquals(entry, new TeacherAvailability(new Teacher("T2", "Maria"), DayOfWeek.MONDAY, List.of(first)));
    }

    @Test
    void weekendsAndRepeatedPeriodsAreInvalid() {
        for (DayOfWeek day : List.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)) {
            try {
                new TeacherAvailability(teacher, day, List.of());
                fail("Weekend entry accepted");
            } catch (IllegalArgumentException expected) {
                assertFalse(expected.getMessage().isBlank());
            }
        }
        try {
            new TeacherAvailability(teacher, DayOfWeek.MONDAY, List.of(first, last, new Period(1)));
            fail("Repeated period accepted");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("distinct"));
        }
    }

    @Test
    void requiredFieldsAndPeriodElementsCannotBeNull() {
        assertMissing(null, DayOfWeek.MONDAY, List.of());
        assertMissing(teacher, null, List.of());
        assertMissing(teacher, DayOfWeek.MONDAY, null);
        List<Period> invalid = new ArrayList<>();
        invalid.add(null);
        assertMissing(teacher, DayOfWeek.MONDAY, invalid);
    }

    private void assertMissing(Teacher person, DayOfWeek day, List<Period> periods) {
        try {
            new TeacherAvailability(person, day, periods);
            fail("Missing value accepted");
        } catch (NullPointerException expected) {
            assertNotNull(expected.getMessage());
        }
    }
}
