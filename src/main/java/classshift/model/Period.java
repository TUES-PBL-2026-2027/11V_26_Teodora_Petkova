package classshift.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A numbered slot within a school day, starting at one. */
public class Period implements Comparable<Period> {
    private int number;

    public Period(int number) {
        if (number < 1 || number > 8) {
            throw new IllegalArgumentException("Period number must be between 1 and 8");
        }
        this.number = number;
    }

    public int getNumber() {
        return number;
    }

    @Override
    public int compareTo(Period other) {
        return Integer.compare(number, other.number);
    }

    // Lessons and absences both require distinct periods in chronological order.
    static List<Period> orderedCopy(List<Period> periods) {
        if (periods.isEmpty()) {
            throw new IllegalArgumentException("At least one period is required");
        }
        List<Period> ordered = new ArrayList<>();
        for (Period period : periods) {
            ordered.add(Objects.requireNonNull(period, "period"));
        }
        Collections.sort(ordered);
        for (int i = 1; i < ordered.size(); i++) {
            if (ordered.get(i).equals(ordered.get(i - 1))) {
                throw new IllegalArgumentException("Periods must be distinct");
            }
        }
        return List.copyOf(ordered);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Period)) {
            return false;
        }
        Period other = (Period) obj;
        return number == other.number;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(number);
    }

    @Override
    public String toString() {
        return "Period[number=" + number + "]";
    }
}
