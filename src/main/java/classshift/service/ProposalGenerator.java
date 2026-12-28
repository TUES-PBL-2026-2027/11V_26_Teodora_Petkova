package classshift.service;

import classshift.model.AffectedLesson;
import classshift.model.ChangeItem;
import classshift.model.Proposal;
import classshift.strategy.SchedulingStrategy;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ProposalGenerator {
    private final List<SchedulingStrategy> strategies;
    private final ProposalValidator validator;
    private final Clock clock;

    public ProposalGenerator(List<SchedulingStrategy> strategies, ProposalValidator validator) {
        this(strategies, validator, Clock.systemDefaultZone());
    }

    public ProposalGenerator(List<SchedulingStrategy> strategies, ProposalValidator validator, Clock clock) {
        this.strategies = List.copyOf(strategies);
        this.validator = validator;
        this.clock = clock;
    }

    public List<Proposal> generateProposals(AffectedLesson affected) {
        LocalDate today = LocalDate.now(clock);
        if (!SchedulingStrategy.isTeachingDate(affected.getOriginalDate(), today)) {
            return List.of();
        }

        List<Proposal> candidates = new ArrayList<>();
        for (SchedulingStrategy strategy : strategies) {
            candidates.addAll(strategy.generateProposals(affected));
        }
        return validAlternatives(affected, candidates, today);
    }

    List<Proposal> validAlternatives(AffectedLesson affected, List<Proposal> candidates, LocalDate today) {
        List<Proposal> result = new ArrayList<>();
        for (Proposal proposal : candidates) {
            if (matchesRequest(proposal, affected, today) && validator.validate(proposal).isValid()
                    && !isDuplicate(result, proposal)) {
                result.add(proposal);
            }
        }
        return result;
    }

    private boolean matchesRequest(Proposal proposal, AffectedLesson affected, LocalDate today) {
        boolean found = false;
        for (ChangeItem change : proposal.getChanges()) {
            if (!SchedulingStrategy.isTeachingDate(change.getOriginalDate(), today)
                    || (change.getProposedDate() != null
                    && !SchedulingStrategy.isTeachingDate(change.getProposedDate(), today))) {
                return false;
            }
            // Only the requested occurrence carries the caller's educational priority.
            if (change.getLesson().equals(affected.getLesson())
                    && change.getOriginalDate().equals(affected.getOriginalDate())) {
                found = change.getPriority() == affected.getPriority();
            }
        }
        return found;
    }

    private boolean isDuplicate(List<Proposal> accepted, Proposal candidate) {
        for (Proposal existing : accepted) {
            if (sameChanges(existing.getChanges(), candidate.getChanges())) {
                return true;
            }
        }
        return false;
    }

    // Validation guarantees one change per original occurrence, so order is irrelevant.
    private boolean sameChanges(List<ChangeItem> first, List<ChangeItem> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (ChangeItem a : first) {
            boolean found = false;
            for (ChangeItem b : second) {
                if (a.getType() == b.getType() && a.getLesson().equals(b.getLesson())
                        && a.getOriginalDate().equals(b.getOriginalDate())
                        && Objects.equals(a.getProposedDate(), b.getProposedDate())
                        && Objects.equals(a.getProposedTeacher(), b.getProposedTeacher())
                        && Objects.equals(a.getProposedRoom(), b.getProposedRoom())
                        && a.getProposedPeriods().equals(b.getProposedPeriods())) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }
}
