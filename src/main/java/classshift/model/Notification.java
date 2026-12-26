package classshift.model;

import java.util.Objects;

public class Notification {
    private String id;
    private Proposal proposal;
    private Student student;
    private NotificationStatus status;

    public Notification(String id, Proposal proposal, Student student) {
        EntityId.validate(id);
        Objects.requireNonNull(proposal, "proposal");
        Objects.requireNonNull(student, "student");
        this.id = id;
        this.proposal = proposal;
        this.student = student;
        this.status = NotificationStatus.PENDING;
    }

    public String getId() {
        return id;
    }

    public Proposal getProposal() {
        return proposal;
    }

    public Student getStudent() {
        return student;
    }

    public NotificationStatus getStatus() {
        return status;
    }

    public void markAsSent() {
        if (status != NotificationStatus.PENDING) {
            throw new IllegalStateException("Only a pending notification can be sent");
        }
        status = NotificationStatus.SENT;
    }

    public void markAsFailed() {
        if (status != NotificationStatus.PENDING) {
            throw new IllegalStateException("Only a pending notification can be failed");
        }
        status = NotificationStatus.FAILED;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Notification)) {
            return false;
        }
        Notification other = (Notification) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Notification[id=" + id + ", proposal=" + proposal
                + ", student=" + student
                + ", status=" + status + "]";
    }
}
