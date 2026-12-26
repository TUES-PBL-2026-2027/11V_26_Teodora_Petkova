package classshift.repository;

import classshift.model.Subject;

import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface SubjectRepository {
    void save(Subject subject);

    Subject findById(String id);

    List<Subject> findAll();
}
