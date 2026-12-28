package classshift.model;

/** A proposal and its score at the time of ranking. */
public class ScoredProposal {
    private final Proposal proposal;
    private final ProposalScore score;
    private final int cancelledPeriodCount;

    public ScoredProposal(Proposal proposal, ProposalScore score) {
        this.proposal = proposal;
        this.score = score;
        int periods = 0;
        for (ChangeItem change : proposal.getChanges()) {
            if (change.getType() == ChangeType.CANCEL) {
                periods += change.getLesson().getPeriods().size();
            }
        }
        this.cancelledPeriodCount = periods;
    }

    public Proposal getProposal() {
        return proposal;
    }

    public ProposalScore getScore() {
        return score;
    }

    public int getCancelledPeriodCount() {
        return cancelledPeriodCount;
    }
}
