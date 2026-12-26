package classshift.repository.memory;

import classshift.model.Teacher;
import classshift.repository.TeacherRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryTeacherRepository implements TeacherRepository {
    private LinkedHashMap<String, Teacher> entries = new LinkedHashMap<>();

    @Override
    public void save(Teacher teacher) {
        Objects.requireNonNull(teacher, "teacher");
        entries.put(teacher.getId(), teacher);
    }

    @Override
    public Teacher findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Teacher> findAll() {
        return new ArrayList<>(entries.values());
    }
}
