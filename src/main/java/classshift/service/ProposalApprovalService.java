package classshift.service;

import classshift.model.Proposal;
import classshift.model.ProposalStatus;
import classshift.model.ValidationResult;
import classshift.repository.ProposalRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * Assumes one administrator making decisions sequentially. Concurrent approval
 * will require a transaction covering retrieval, fresh validation and persistence.
 */
public class ProposalApprovalService {
    private final ProposalRepository proposals;
    private final ProposalValidator validator;
    private final NotificationService notifications;

    public ProposalApprovalService(ProposalRepository proposals, ProposalValidator validator,
                                   NotificationService notifications) {
        this.proposals = proposals;
        this.validator = validator;
        this.notifications = java.util.Objects.requireNonNull(notifications, "notifications");
    }

    /** Submit a new proposal without overwriting an existing review or decision. */
    public void savePending(Proposal proposal) {
        if (proposals.findById(proposal.getId()) != null) {
            throw new IllegalArgumentException("Proposal already exists: " + proposal.getId());
        }
        requireValid(proposal);
        proposals.save(copyPending(proposal));
    }

    public List<Proposal> getPendingProposals() {
        List<Proposal> pending = new ArrayList<>();
        for (Proposal proposal : proposals.findByStatus(ProposalStatus.PENDING)) {
            pending.add(copyPending(proposal));
        }
        return pending;
    }

    public Proposal approve(String id) {
        Proposal proposal = loadPending(id);
        requireValid(proposal);
        proposal.approve();
        proposals.save(proposal);
        // Approval is already persisted. Retry only notification generation if it fails.
        try {
            notifications.generatePending(id);
        } catch (RuntimeException failure) {
            System.getLogger(ProposalApprovalService.class.getName()).log(System.Logger.Level.WARNING,
                    "Proposal " + id + " was approved. Retry notification generation for this ID.", failure);
        }
        return proposal;
    }

    public Proposal reject(String id) {
        Proposal proposal = loadPending(id);
        proposal.reject();
        proposals.save(proposal);
        return proposal;
    }

    private Proposal loadPending(String id) {
        Proposal stored = proposals.findById(id);
        if (stored == null) {
            throw new IllegalArgumentException("Unknown proposal: " + id);
        }
        if (stored.getStatus() != ProposalStatus.PENDING) {
            throw new IllegalStateException("Proposal " + id + " is already " + stored.getStatus());
        }
        // Decide on a copy so a failed save cannot mutate the stored pending object.
        return copyPending(stored);
    }

    private Proposal copyPending(Proposal proposal) {
        return new Proposal(proposal.getId(), proposal.getDate(), proposal.getChanges());
    }

    private void requireValid(Proposal proposal) {
        ValidationResult result = validator.validateForApproval(proposal);
        if (!result.isValid()) {
            throw new IllegalArgumentException("Invalid proposal " + proposal.getId() + ": "
                    + String.join(" ", result.getErrors()));
        }
    }
}
