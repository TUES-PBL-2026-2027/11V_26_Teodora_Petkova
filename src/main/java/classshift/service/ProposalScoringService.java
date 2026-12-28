package classshift.service;

import classshift.model.*;

/**
 * Lower totals are better. Each changed occurrence costs 5 points, plus 5 per
 * substitution, 10 per cross-date move and 100 per preferred cancellation
 * (0 for optional). Required cancellations are invalid.
 *
 * For each affected class and date, subtract the effective timetable from the
 * simulated one. Add 30 * gapDelta + 3 * spanDelta + 25 * max(0, spanDelta).
 * An unchanged day contributes zero. Improvements can reduce the total below zero.
 */
public class ProposalScoringService {
    /** Distinguishes an ineligible proposal from unrelated errors during scoring. */
    public static class InvalidProposalException extends IllegalArgumentException {
        private InvalidProposalException(String message) {
            super(message);
        }
    }

    private static final int PREFERRED_CANCELLATION = 100;
    private static final int OPTIONAL_CANCELLATION = 0;
    private static final int INTERNAL_GAP = 30;
    private static final int DAY_EXTENSION = 25;
    private static final int DAY_SPAN = 3;
    private static final int CHANGED_OCCURRENCE = 5;
    private static final int SUBSTITUTION = 5;
    private static final int CROSS_DATE_MOVE = 10;

    private final TimetableMetricsService metrics;
    private final ProposalValidator validator;

    public ProposalScoringService(TimetableMetricsService metrics, ProposalValidator validator) {
        this.metrics = metrics;
        this.validator = validator;
    }

    /** @throws InvalidProposalException if the proposal is invalid or no longer pending */
    public ProposalScore score(Proposal proposal) {
        ValidationResult validation = validator.validate(proposal);
        if (!validation.isValid()) {
            throw new InvalidProposalException(String.join(" ", validation.getErrors()));
        }

        int cancellations = 0;
        int substitutions = 0;
        int crossDateMoves = 0;
        for (ChangeItem change : proposal.getChanges()) {
            // The priority on a moved partner may be a technical placeholder.
            if (change.getType() == ChangeType.CANCEL) {
                cancellations += cancellationPenalty(change.getPriority());
            } else if (change.getType() == ChangeType.SUBSTITUTE) {
                substitutions += SUBSTITUTION;
            } else if (change.getType() == ChangeType.MOVE
                    && !change.getOriginalDate().equals(change.getProposedDate())) {
                crossDateMoves += CROSS_DATE_MOVE;
            }
        }

        int gaps = 0;
        int extensions = 0;
        int spans = 0;
        for (TimetableMetricsChange day : metrics.compareValidated(proposal)) {
            TimetableMetrics before = day.getBefore();
            TimetableMetrics after = day.getAfter();
            int spanDelta = after.getSchoolDaySpan() - before.getSchoolDaySpan();
            gaps += INTERNAL_GAP * (after.getInternalGapCount() - before.getInternalGapCount());
            extensions += DAY_EXTENSION * Math.max(0, spanDelta);
            spans += DAY_SPAN * spanDelta;
        }

        // Validation guarantees exactly one change per targeted occurrence.
        int changes = CHANGED_OCCURRENCE * proposal.getChanges().size();
        return new ProposalScore(cancellations, gaps, extensions, spans, changes, substitutions, crossDateMoves);
    }

    private int cancellationPenalty(LessonPriority priority) {
        if (priority == LessonPriority.PREFERRED) {
            return PREFERRED_CANCELLATION;
        }
        if (priority == LessonPriority.OPTIONAL) {
            return OPTIONAL_CANCELLATION;
        }
        throw new InvalidProposalException("A required lesson cannot be cancelled");
    }
}
