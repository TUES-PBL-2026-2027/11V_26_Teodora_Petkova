package classshift.model;

/**
 * Metrics for one class on one date. An empty day has zero for every value,
 * including both endpoints. Actual teaching periods are numbered 1 through 8.
 */
public class TimetableMetrics {
    private final int lessonCount;
    private final int occupiedPeriodCount;
    private final int firstOccupiedPeriod;
    private final int lastOccupiedPeriod;

    public TimetableMetrics(int lessonCount, int occupiedPeriodCount, int firstOccupiedPeriod, int lastOccupiedPeriod) {
        this.lessonCount = lessonCount;
        this.occupiedPeriodCount = occupiedPeriodCount;
        this.firstOccupiedPeriod = firstOccupiedPeriod;
        this.lastOccupiedPeriod = lastOccupiedPeriod;
    }

    public int getLessonCount() {
        return lessonCount;
    }

    public int getOccupiedPeriodCount() {
        return occupiedPeriodCount;
    }

    public int getFirstOccupiedPeriod() {
        return firstOccupiedPeriod;
    }

    public int getLastOccupiedPeriod() {
        return lastOccupiedPeriod;
    }

    public int getSchoolDaySpan() {
        if (occupiedPeriodCount == 0) {
            return 0;
        }
        return lastOccupiedPeriod - firstOccupiedPeriod + 1;
    }

    public int getInternalGapCount() {
        return getSchoolDaySpan() - occupiedPeriodCount;
    }
}
