package classshift.service;

import classshift.model.AffectedLesson;
import classshift.model.Proposal;
import classshift.strategy.SchedulingStrategy;

import java.util.ArrayList;
import java.util.List;

public class ProposalGenerator {
    private final List<SchedulingStrategy> strategies;

    public ProposalGenerator(List<SchedulingStrategy> strategies) {
        this.strategies = List.copyOf(strategies);
    }

    public List<Proposal> generateProposals(AffectedLesson affected) {
        List<Proposal> result = new ArrayList<>();
        for (SchedulingStrategy strategy : strategies) {
            result.addAll(strategy.generateProposals(affected));
        }
        return result;
    }
}
