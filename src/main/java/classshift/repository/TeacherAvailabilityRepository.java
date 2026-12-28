package classshift.repository;

import classshift.model.Teacher;
import classshift.model.TeacherAvailability;

import java.time.DayOfWeek;
import java.util.List;

public interface TeacherAvailabilityRepository {
    /** Replaces any previous entry for the same teacher ID and weekday. */
    void save(TeacherAvailability availability);

    /** Returns null if working availability has not been configured. */
    TeacherAvailability findByTeacherAndDayOfWeek(Teacher teacher, DayOfWeek day);

    List<TeacherAvailability> findByTeacher(Teacher teacher);

    List<TeacherAvailability> findAll();
}
