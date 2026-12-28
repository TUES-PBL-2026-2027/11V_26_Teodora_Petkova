package classshift.repository.memory;

import classshift.model.Teacher;
import classshift.model.TeacherAvailability;
import classshift.repository.TeacherAvailabilityRepository;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryTeacherAvailabilityRepository implements TeacherAvailabilityRepository {
    private final LinkedHashMap<String, TeacherAvailability> entries = new LinkedHashMap<>();

    private String key(Teacher teacher, DayOfWeek day) {
        return teacher.getId() + ":" + day.name();
    }

    @Override
    public void save(TeacherAvailability availability) {
        Objects.requireNonNull(availability, "availability");
        entries.put(key(availability.getTeacher(), availability.getDayOfWeek()), availability);
    }

    @Override
    public TeacherAvailability findByTeacherAndDayOfWeek(Teacher teacher, DayOfWeek day) {
        return entries.get(key(teacher, day));
    }

    @Override
    public List<TeacherAvailability> findByTeacher(Teacher teacher) {
        List<TeacherAvailability> matches = new ArrayList<>();
        for (TeacherAvailability entry : entries.values()) {
            if (entry.getTeacher().equals(teacher)) {
                matches.add(entry);
            }
        }
        return matches;
    }

    @Override
    public List<TeacherAvailability> findAll() {
        return new ArrayList<>(entries.values());
    }
}
