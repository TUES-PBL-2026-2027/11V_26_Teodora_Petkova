package classshift.repository.memory;

import classshift.model.Notification;
import classshift.model.NotificationStatus;
import classshift.model.Proposal;
import classshift.model.Student;
import classshift.repository.NotificationRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryNotificationRepository implements NotificationRepository {
    private LinkedHashMap<String, Notification> entries = new LinkedHashMap<>();

    @Override
    public void save(Notification notification) {
        Objects.requireNonNull(notification, "notification");
        entries.put(notification.getId(), notification);
    }

    @Override
    public Notification findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Notification> findAll() {
        return new ArrayList<>(entries.values());
    }

    @Override
    public List<Notification> findByStudent(Student student) {
        List<Notification> matches = new ArrayList<>();
        for (Notification notification : entries.values()) {
            if (notification.getStudent().equals(student)) {
                matches.add(notification);
            }
        }
        return matches;
    }

    @Override
    public List<Notification> findByProposal(Proposal proposal) {
        List<Notification> matches = new ArrayList<>();
        for (Notification notification : entries.values()) {
            if (notification.getProposal().equals(proposal)) {
                matches.add(notification);
            }
        }
        return matches;
    }

    @Override
    public List<Notification> findByStatus(NotificationStatus status) {
        List<Notification> matches = new ArrayList<>();
        for (Notification notification : entries.values()) {
            if (notification.getStatus() == status) {
                matches.add(notification);
            }
        }
        return matches;
    }
}
