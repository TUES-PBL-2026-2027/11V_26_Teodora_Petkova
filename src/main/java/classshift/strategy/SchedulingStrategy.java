package classshift.strategy;

import classshift.model.AffectedLesson;
import classshift.model.Proposal;

import java.util.List;

public interface SchedulingStrategy {
    List<Proposal> generateProposals(AffectedLesson affected);
}
