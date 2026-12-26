package classshift.repository.memory;

import classshift.model.SchoolClass;
import classshift.model.Student;
import classshift.repository.StudentRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryStudentRepository implements StudentRepository {
    private LinkedHashMap<String, Student> entries = new LinkedHashMap<>();

    @Override
    public void save(Student student) {
        Objects.requireNonNull(student, "student");
        entries.put(student.getSchoolEmail(), student);
    }

    @Override
    public Student findByEmail(String email) {
        return entries.get(email);
    }

    @Override
    public List<Student> findAll() {
        return new ArrayList<>(entries.values());
    }

    @Override
    public List<Student> findBySchoolClass(SchoolClass schoolClass) {
        List<Student> matches = new ArrayList<>();
        for (Student student : entries.values()) {
            if (student.getSchoolClass().equals(schoolClass)) {
                matches.add(student);
            }
        }
        return matches;
    }
}
