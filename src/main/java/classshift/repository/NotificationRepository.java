package classshift.repository;

import classshift.model.Notification;
import classshift.model.NotificationStatus;
import classshift.model.Proposal;
import classshift.model.Student;

import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface NotificationRepository {
    void save(Notification notification);

    Notification findById(String id);

    List<Notification> findAll();

    List<Notification> findByStudent(Student student);

    List<Notification> findByProposal(Proposal proposal);

    List<Notification> findByStatus(NotificationStatus status);
}
