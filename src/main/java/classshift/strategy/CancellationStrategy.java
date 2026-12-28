package classshift.strategy;

import classshift.model.AffectedLesson;
import classshift.model.ChangeItem;
import classshift.model.LessonPriority;
import classshift.model.Proposal;
import classshift.service.ProposalValidator;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class CancellationStrategy implements SchedulingStrategy {
    private final ProposalValidator validator;
    private final Clock clock;

    public CancellationStrategy(ProposalValidator validator) {
        this(validator, Clock.systemDefaultZone());
    }

    public CancellationStrategy(ProposalValidator validator, Clock clock) {
        this.validator = validator;
        this.clock = clock;
    }

    @Override
    public List<Proposal> generateProposals(AffectedLesson affected) {
        LocalDate today = LocalDate.now(clock);
        if (affected.getPriority() == LessonPriority.REQUIRED || affected.getOriginalDate().isBefore(today)) {
            return List.of();
        }

        ChangeItem cancellation = ChangeItem.cancel(affected);
        Proposal proposal = new Proposal(UUID.randomUUID().toString(), today, List.of(cancellation));
        if (!validator.validate(proposal).isValid()) {
            return List.of();
        }
        return List.of(proposal);
    }
}
