package classshift.model;

/** Penalty points per component. Improvements in gaps and day span can be negative. */
public class ProposalScore {
    private final int cancellationPenalty;
    private final int internalGapPenalty;
    private final int dayExtensionPenalty;
    private final int daySpanPenalty;
    private final int changedOccurrencePenalty;
    private final int substitutionPenalty;
    private final int crossDateMovePenalty;

    public ProposalScore(int cancellationPenalty, int internalGapPenalty, int dayExtensionPenalty,
                         int daySpanPenalty, int changedOccurrencePenalty, int substitutionPenalty,
                         int crossDateMovePenalty) {
        this.cancellationPenalty = cancellationPenalty;
        this.internalGapPenalty = internalGapPenalty;
        this.dayExtensionPenalty = dayExtensionPenalty;
        this.daySpanPenalty = daySpanPenalty;
        this.changedOccurrencePenalty = changedOccurrencePenalty;
        this.substitutionPenalty = substitutionPenalty;
        this.crossDateMovePenalty = crossDateMovePenalty;
    }

    public int getCancellationPenalty() {
        return cancellationPenalty;
    }

    public int getInternalGapPenalty() {
        return internalGapPenalty;
    }

    public int getDayExtensionPenalty() {
        return dayExtensionPenalty;
    }

    public int getDaySpanPenalty() {
        return daySpanPenalty;
    }

    public int getChangedOccurrencePenalty() {
        return changedOccurrencePenalty;
    }

    public int getSubstitutionPenalty() {
        return substitutionPenalty;
    }

    public int getCrossDateMovePenalty() {
        return crossDateMovePenalty;
    }

    public int getTimetablePenalty() {
        return internalGapPenalty + dayExtensionPenalty + daySpanPenalty;
    }

    public int getTotalPenalty() {
        return cancellationPenalty + getTimetablePenalty() + changedOccurrencePenalty
                + substitutionPenalty + crossDateMovePenalty;
    }
}
