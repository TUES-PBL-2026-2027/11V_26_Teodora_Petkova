package classshift.repository;

import classshift.model.Lesson;
import classshift.model.Room;
import classshift.model.SchoolClass;
import classshift.model.Teacher;

import java.time.DayOfWeek;
import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface LessonRepository {
    void save(Lesson lesson);

    Lesson findById(String id);

    List<Lesson> findAll();

    List<Lesson> findByDayOfWeek(DayOfWeek day);

    List<Lesson> findByTeacher(Teacher teacher);

    List<Lesson> findBySchoolClass(SchoolClass schoolClass);

    List<Lesson> findByRoom(Room room);
}
