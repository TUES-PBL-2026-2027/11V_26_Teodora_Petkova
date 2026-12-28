package classshift;

import classshift.model.Period;
import classshift.model.Teacher;
import classshift.model.TeacherAvailability;
import classshift.repository.TeacherAvailabilityRepository;

import java.time.DayOfWeek;
import java.util.List;

/** Explicit full-week schedules for fixtures that focus on other scheduling rules. */
public class WorkingWeek {
    public static void configure(TeacherAvailabilityRepository repository, Teacher... teachers) {
        List<Period> periods = List.of(new Period(1), new Period(2), new Period(3), new Period(4),
                new Period(5), new Period(6), new Period(7), new Period(8));
        for (Teacher teacher : teachers) {
            for (int day = 1; day <= 5; day++) {
                repository.save(new TeacherAvailability(teacher, DayOfWeek.of(day), periods));
            }
        }
    }
}
