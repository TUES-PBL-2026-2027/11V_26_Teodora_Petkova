package classshift.repository.memory;

import classshift.model.Lesson;
import classshift.model.Room;
import classshift.model.SchoolClass;
import classshift.model.Teacher;
import classshift.repository.LessonRepository;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryLessonRepository implements LessonRepository {
    private LinkedHashMap<String, Lesson> entries = new LinkedHashMap<>();

    @Override
    public void save(Lesson lesson) {
        Objects.requireNonNull(lesson, "lesson");
        entries.put(lesson.getId(), lesson);
    }

    @Override
    public Lesson findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Lesson> findAll() {
        return new ArrayList<>(entries.values());
    }

    @Override
    public List<Lesson> findByDayOfWeek(DayOfWeek day) {
        List<Lesson> matches = new ArrayList<>();
        for (Lesson lesson : entries.values()) {
            if (lesson.getDayOfWeek() == day) {
                matches.add(lesson);
            }
        }
        return matches;
    }

    @Override
    public List<Lesson> findByTeacher(Teacher teacher) {
        List<Lesson> matches = new ArrayList<>();
        for (Lesson lesson : entries.values()) {
            if (lesson.getTeacher().equals(teacher)) {
                matches.add(lesson);
            }
        }
        return matches;
    }

    @Override
    public List<Lesson> findBySchoolClass(SchoolClass schoolClass) {
        List<Lesson> matches = new ArrayList<>();
        for (Lesson lesson : entries.values()) {
            if (lesson.getSchoolClass().equals(schoolClass)) {
                matches.add(lesson);
            }
        }
        return matches;
    }

    @Override
    public List<Lesson> findByRoom(Room room) {
        List<Lesson> matches = new ArrayList<>();
        for (Lesson lesson : entries.values()) {
            if (lesson.getRoom().equals(room)) {
                matches.add(lesson);
            }
        }
        return matches;
    }
}
