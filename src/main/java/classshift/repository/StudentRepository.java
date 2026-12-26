package classshift.repository;

import classshift.model.SchoolClass;
import classshift.model.Student;

import java.util.List;

/**
 * Saves new entries or replaces the entry with the same school email. Saving null is rejected.
 * A missing email returns null. List queries return a new list, empty if nothing matches.
 */
public interface StudentRepository {
    void save(Student student);

    Student findByEmail(String email);

    List<Student> findAll();

    List<Student> findBySchoolClass(SchoolClass schoolClass);
}
