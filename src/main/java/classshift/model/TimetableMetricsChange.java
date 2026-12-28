package classshift.model;

import java.time.LocalDate;

/** The effective and hypothetical timetable metrics for one affected class and date. */
public class TimetableMetricsChange {
    private final SchoolClass schoolClass;
    private final LocalDate date;
    private final TimetableMetrics before;
    private final TimetableMetrics after;

    public TimetableMetricsChange(SchoolClass schoolClass, LocalDate date,
                                  TimetableMetrics before, TimetableMetrics after) {
        this.schoolClass = schoolClass;
        this.date = date;
        this.before = before;
        this.after = after;
    }

    public SchoolClass getSchoolClass() {
        return schoolClass;
    }

    public LocalDate getDate() {
        return date;
    }

    public TimetableMetrics getBefore() {
        return before;
    }

    public TimetableMetrics getAfter() {
        return after;
    }
}
