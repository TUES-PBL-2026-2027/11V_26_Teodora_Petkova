package classshift.service;

import classshift.model.Proposal;
import classshift.model.ProposalScore;
import classshift.model.ScoredProposal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

public class ProposalRankingService {
    private final ProposalScoringService scoring;

    public ProposalRankingService(ProposalScoringService scoring) {
        this.scoring = scoring;
    }

    /** Returns eligible proposals from lowest to highest penalty without reordering the input. */
    public List<ScoredProposal> rank(Collection<Proposal> proposals) {
        List<ScoredProposal> ranked = new ArrayList<>();
        for (Proposal proposal : proposals) {
            try {
                ProposalScore score = scoring.score(proposal);
                ranked.add(new ScoredProposal(proposal, score));
            } catch (ProposalScoringService.InvalidProposalException invalid) {
                // Ineligible proposals have no competitive score.
                continue;
            }
        }
        // List.sort is stable, so complete ties retain their input order.
        ranked.sort(new RankingOrder());
        return ranked;
    }

    private static class RankingOrder implements Comparator<ScoredProposal> {
        @Override
        public int compare(ScoredProposal first, ScoredProposal second) {
            int byPenalty = Integer.compare(first.getScore().getTotalPenalty(), second.getScore().getTotalPenalty());
            if (byPenalty != 0) {
                return byPenalty;
            }
            int byPeriods = Integer.compare(first.getCancelledPeriodCount(), second.getCancelledPeriodCount());
            if (byPeriods != 0) {
                return byPeriods;
            }
            return Integer.compare(first.getProposal().getChanges().size(), second.getProposal().getChanges().size());
        }
    }
}
