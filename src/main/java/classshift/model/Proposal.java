package classshift.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public class Proposal {
    private String id;
    private LocalDate date;
    private ProposalStatus status;
    private List<ChangeItem> changes;

    public Proposal(String id, LocalDate date, List<ChangeItem> changes) {
        EntityId.validate(id);
        Objects.requireNonNull(date, "date");
        changes = List.copyOf(changes);
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("A proposal must include at least one change");
        }
        this.id = id;
        this.date = date;
        this.status = ProposalStatus.PENDING;
        this.changes = changes;
    }

    public String getId() {
        return id;
    }

    /** Creation date. Each change has its own original and destination dates. */
    public LocalDate getDate() {
        return date;
    }

    public ProposalStatus getStatus() {
        return status;
    }

    public void approve() {
        if (status != ProposalStatus.PENDING) {
            throw new IllegalStateException("Only a pending proposal can be approved");
        }
        status = ProposalStatus.APPROVED;
    }

    public void reject() {
        if (status != ProposalStatus.PENDING) {
            throw new IllegalStateException("Only a pending proposal can be rejected");
        }
        status = ProposalStatus.REJECTED;
    }

    public List<ChangeItem> getChanges() {
        return changes;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Proposal)) {
            return false;
        }
        Proposal other = (Proposal) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Proposal[id=" + id + ", date=" + date
                + ", status=" + status
                + ", changes=" + changes + "]";
    }
}
