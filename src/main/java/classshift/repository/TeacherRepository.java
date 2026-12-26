package classshift.repository;

import classshift.model.Teacher;

import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface TeacherRepository {
    void save(Teacher teacher);

    Teacher findById(String id);

    List<Teacher> findAll();
}
