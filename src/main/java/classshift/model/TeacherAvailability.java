package classshift.model;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Objects;

/** Weekly working periods for one teacher. An empty list means a non-working day. */
public class TeacherAvailability {
    private final Teacher teacher;
    private final DayOfWeek dayOfWeek;
    private final List<Period> availablePeriods;

    public TeacherAvailability(Teacher teacher, DayOfWeek dayOfWeek, List<Period> availablePeriods) {
        this.teacher = Objects.requireNonNull(teacher, "teacher");
        this.dayOfWeek = Objects.requireNonNull(dayOfWeek, "dayOfWeek");
        Objects.requireNonNull(availablePeriods, "availablePeriods");
        if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
            throw new IllegalArgumentException("Working availability must be Monday through Friday");
        }
        this.availablePeriods = availablePeriods.isEmpty() ? List.of() : Period.orderedCopy(availablePeriods);
    }

    public Teacher getTeacher() {
        return teacher;
    }

    public DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    public List<Period> getAvailablePeriods() {
        return availablePeriods;
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof TeacherAvailability)) {
            return false;
        }
        TeacherAvailability other = (TeacherAvailability) obj;
        return teacher.equals(other.teacher) && dayOfWeek == other.dayOfWeek;
    }

    @Override
    public int hashCode() {
        return Objects.hash(teacher, dayOfWeek);
    }
}
