package classshift.service;

import classshift.model.*;
import classshift.repository.NotificationRepository;
import classshift.repository.ProposalRepository;
import classshift.repository.StudentRepository;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class NotificationService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private final ProposalRepository proposals;
    private final StudentRepository students;
    private final NotificationRepository notifications;

    public NotificationService(ProposalRepository proposals, StudentRepository students,
                               NotificationRepository notifications) {
        this.proposals = proposals;
        this.students = students;
        this.notifications = notifications;
    }

    /**
     * Returns only newly saved notifications. Retry with the same ID after a partial
     * failure. Existing recipients are skipped regardless of notification status.
     */
    public List<Notification> generatePending(String proposalId) {
        Proposal proposal = proposals.findById(proposalId);
        if (proposal == null) {
            throw new IllegalArgumentException("Unknown proposal: " + proposalId);
        }
        if (proposal.getStatus() != ProposalStatus.APPROVED) {
            return List.of();
        }

        Set<SchoolClass> classes = new LinkedHashSet<>();
        for (ChangeItem change : proposal.getChanges()) {
            classes.add(change.getLesson().getSchoolClass());
        }
        Set<Student> recipients = new HashSet<>();
        for (Notification existing : notifications.findByProposal(proposal)) {
            recipients.add(existing.getStudent());
        }

        List<Notification> created = new ArrayList<>();
        for (SchoolClass schoolClass : classes) {
            for (Student student : students.findBySchoolClass(schoolClass)) {
                if (recipients.add(student)) {
                    Notification notification = new Notification(UUID.randomUUID().toString(), proposal, student);
                    notifications.save(notification);
                    created.add(notification);
                }
            }
        }
        return created;
    }

    public String buildMessage(Notification notification) {
        SchoolClass schoolClass = notification.getStudent().getSchoolClass();
        List<String> lines = new ArrayList<>();
        for (ChangeItem change : notification.getProposal().getChanges()) {
            Lesson lesson = change.getLesson();
            if (!schoolClass.equals(lesson.getSchoolClass())) {
                continue;
            }
            String original = lesson.getSubject().getName() + " (" + slot(change.getOriginalDate(),
                    lesson.getPeriods()) + ")";
            if (change.getType() == ChangeType.CANCEL) {
                lines.add(original + " отпада.");
                continue;
            }
            String destination = slot(change.getProposedDate(), change.getProposedPeriods())
                    + ", стая " + change.getProposedRoom().getName();
            if (change.getType() == ChangeType.SUBSTITUTE) {
                if (change.getOriginalDate().equals(change.getProposedDate())
                        && lesson.getPeriods().equals(change.getProposedPeriods())) {
                    destination = "стая " + change.getProposedRoom().getName();
                }
                lines.add(original + " — заместващ учител " + change.getProposedTeacher().getName()
                        + ", " + destination + ".");
            } else {
                lines.add(original + " се премества на " + destination + ".");
            }
        }
        return String.join("\n", lines);
    }

    private String slot(LocalDate date, List<Period> periods) {
        String range = String.valueOf(periods.getFirst().getNumber());
        if (periods.size() > 1) {
            range += "–" + periods.getLast().getNumber();
        }
        return date.format(DATE) + (periods.size() == 1 ? ", час " : ", часове ") + range;
    }
}
