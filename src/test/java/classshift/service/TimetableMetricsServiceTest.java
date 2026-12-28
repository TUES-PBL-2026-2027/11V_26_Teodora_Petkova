package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
import classshift.repository.memory.InMemoryTeacherAvailabilityRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TimetableMetricsServiceTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final SchoolClass other = new SchoolClass("C2", "11A");
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);
    private final TimetableMetricsService metrics = new TimetableMetricsService(timetable, validator);

    private Lesson add(String id, SchoolClass schoolClass, LocalDate date, int... numbers) {
        List<Period> periods = new ArrayList<>();
        for (int number : numbers) {
            periods.add(new Period(number));
        }
        Lesson lesson = new Lesson(id, date.getDayOfWeek(), new Teacher("T" + id, id), new Subject("S" + id, id),
                schoolClass, new Room("R" + id, id), periods);
        WorkingWeek.configure(workingHours, lesson.getTeacher());
        lessons.save(lesson);
        return lesson;
    }

    private AffectedLesson source(Lesson lesson, LocalDate date) {
        return new AffectedLesson(lesson, date, LessonPriority.PREFERRED);
    }

    private ChangeItem cancel(Lesson lesson) {
        return ChangeItem.cancel(source(lesson, monday));
    }

    private ChangeItem move(Lesson lesson, LocalDate from, LocalDate to, int start) {
        return ChangeItem.move(source(lesson, from), to, lesson.getRoom(), new Period(start));
    }

    private Proposal proposal(ChangeItem... changes) {
        return new Proposal("P1", monday, List.of(changes));
    }

    private void assertMetrics(TimetableMetrics actual, int count, int occupied, int first, int last,
                               int gaps, int span) {
        assertEquals(count, actual.getLessonCount());
        assertEquals(occupied, actual.getOccupiedPeriodCount());
        assertEquals(first, actual.getFirstOccupiedPeriod());
        assertEquals(last, actual.getLastOccupiedPeriod());
        assertEquals(gaps, actual.getInternalGapCount());
        assertEquals(span, actual.getSchoolDaySpan());
    }

    @Test
    void emptyDayHasZeroEndpointsAndSpan() {
        assertMetrics(metrics.calculate(group, monday), 0, 0, 0, 0, 0, 0);
        assertMetrics(TimetableMetricsService.calculate(List.of()), 0, 0, 0, 0, 0, 0);
    }

    @Test
    void singlePeriodExcludesFreeTimeAtBothEnds() {
        add("Math", group, monday, 5);
        assertMetrics(metrics.calculate(group, monday), 1, 1, 5, 5, 0, 1);
    }

    @Test
    void doubleLessonCountsOnceAndOccupiesTwoPeriods() {
        add("Math", group, monday, 3, 4);
        assertMetrics(metrics.calculate(group, monday), 1, 2, 3, 4, 0, 2);
    }

    @Test
    void continuousDayFiltersOtherClassesAndDates() {
        add("Math", group, monday, 3, 4);
        add("English", group, monday, 5);
        add("History", other, monday, 1, 2);
        add("Biology", group, tuesday, 8);
        assertMetrics(metrics.calculate(group, monday), 2, 3, 3, 5, 0, 3);
        assertMetrics(metrics.calculate(other, monday), 1, 2, 1, 2, 0, 2);
    }

    @Test
    void unorderedCollectionCountsDistinctPeriodsAndMultipleGaps() {
        Lesson last = add("History", group, monday, 7);
        Lesson first = add("Math", group, monday, 2);
        Lesson middle = add("English", group, monday, 4, 5);
        List<ScheduledLesson> day = List.of(new ScheduledLesson(last, monday),
                new ScheduledLesson(first, monday), new ScheduledLesson(middle, monday));
        assertMetrics(TimetableMetricsService.calculate(day), 3, 4, 2, 7, 2, 6);
    }

    @Test
    void overlappingPeriodsAreCountedOnlyOnce() {
        add("Math", group, monday, 2, 3);
        add("English", group, monday, 3, 4);
        assertMetrics(metrics.calculate(group, monday), 2, 3, 2, 4, 0, 3);
    }

    @Test
    void cancellationLeavesInternalGapsAndCompactionCanShortenEitherEnd() {
        Lesson first = add("English", group, monday, 1, 2);
        Lesson math = add("Math", group, monday, 3, 4);
        add("OOP", group, monday, 5, 6);
        Lesson last = add("History", group, monday, 7, 8);
        ChangeItem cancellation = cancel(math);
        assertMetrics(metrics.calculate(group, monday), 4, 8, 1, 8, 0, 8);
        assertMetrics(metrics.calculateAfter(group, monday, proposal(cancellation)), 3, 6, 1, 8, 2, 8);
        Proposal earlier = proposal(cancellation, move(last, monday, monday, 3));
        Proposal later = proposal(cancellation, move(first, monday, monday, 3));
        assertMetrics(metrics.calculateAfter(group, monday, earlier), 3, 6, 1, 6, 0, 6);
        assertMetrics(metrics.calculateAfter(group, monday, later), 3, 6, 3, 8, 0, 6);
    }

    @Test
    void compactionIsIndependentOfChangeOrderAndCountsClassDayOnce() {
        Lesson math = add("Math", group, monday, 3, 4);
        Lesson last = add("History", group, monday, 7, 8);
        add("English", group, monday, 1, 2);
        ChangeItem remove = cancel(math);
        ChangeItem place = move(last, monday, monday, 3);
        for (Proposal candidate : List.of(proposal(remove, place), proposal(place, remove))) {
            List<TimetableMetricsChange> changes = metrics.compare(candidate);
            assertEquals(1, changes.size());
            assertEquals(group, changes.getFirst().getSchoolClass());
            assertEquals(monday, changes.getFirst().getDate());
            assertMetrics(changes.getFirst().getBefore(), 3, 6, 1, 8, 2, 8);
            assertMetrics(changes.getFirst().getAfter(), 2, 4, 1, 4, 0, 4);
        }
    }

    @Test
    void sameDaySwapKeepsBothLessons() {
        Lesson first = add("Math", group, monday, 1, 2);
        Lesson last = add("English", group, monday, 6, 7);
        Proposal swap = proposal(move(first, monday, monday, 6), move(last, monday, monday, 1));
        List<TimetableMetricsChange> changes = metrics.compare(swap);
        assertEquals(1, changes.size());
        assertMetrics(changes.getFirst().getBefore(), 2, 4, 1, 7, 3, 7);
        assertMetrics(changes.getFirst().getAfter(), 2, 4, 1, 7, 3, 7);
    }

    @Test
    void crossDateSwapIncludesBothDaysOnlyOnce() {
        Lesson math = add("Math", group, monday, 1, 2);
        Lesson english = add("English", group, tuesday, 7, 8);
        add("History", group, tuesday, 5);
        Proposal swap = proposal(move(english, tuesday, monday, 1), move(math, monday, tuesday, 7));
        List<TimetableMetricsChange> changes = metrics.compare(swap);
        assertEquals(2, changes.size());
        assertEquals(monday, changes.getFirst().getDate());
        assertEquals(tuesday, changes.getLast().getDate());
        assertMetrics(changes.getFirst().getBefore(), 1, 2, 1, 2, 0, 2);
        assertMetrics(changes.getFirst().getAfter(), 1, 2, 1, 2, 0, 2);
        assertMetrics(changes.getLast().getBefore(), 2, 3, 5, 8, 1, 4);
        assertMetrics(changes.getLast().getAfter(), 2, 3, 5, 8, 1, 4);
    }

    @Test
    void oneWayMoveIncludesEmptySourceAndPreviouslyEmptyDestination() {
        Lesson math = add("Math", group, monday, 2, 3);
        List<TimetableMetricsChange> changes = metrics.compare(proposal(move(math, monday, tuesday, 6)));
        assertEquals(2, changes.size());
        assertMetrics(changes.getFirst().getBefore(), 1, 2, 2, 3, 0, 2);
        assertMetrics(changes.getFirst().getAfter(), 0, 0, 0, 0, 0, 0);
        assertMetrics(changes.getLast().getBefore(), 0, 0, 0, 0, 0, 0);
        assertMetrics(changes.getLast().getAfter(), 1, 2, 6, 7, 0, 2);
    }

    @Test
    void onlyActualClassDatePairsAreIncluded() {
        Lesson math = add("Math", group, monday, 2);
        Lesson english = add("English", other, monday, 5, 6);
        List<TimetableMetricsChange> changes = metrics.compare(proposal(cancel(english), move(math, monday, tuesday, 3)));
        assertEquals(3, changes.size());
        assertEquals(group, changes.get(0).getSchoolClass());
        assertEquals(other, changes.get(1).getSchoolClass());
        assertEquals(group, changes.get(2).getSchoolClass());
        assertMetrics(changes.get(1).getBefore(), 1, 2, 5, 6, 0, 2);
        assertMetrics(changes.get(1).getAfter(), 0, 0, 0, 0, 0, 0);
        assertMetrics(changes.get(2).getAfter(), 1, 1, 3, 3, 0, 1);
    }

    @Test
    void substitutionPreservesOccupiedPeriods() {
        Lesson math = add("Math", group, monday, 3, 4);
        Teacher substitute = new Teacher("T2", "Ivan");
        WorkingWeek.configure(workingHours, substitute);
        Proposal cover = proposal(ChangeItem.substitute(source(math, monday), substitute,
                monday, math.getRoom(), new Period(3)));
        assertMetrics(metrics.calculateAfter(group, monday, cover), 1, 2, 3, 4, 0, 2);
    }

    @Test
    void approvedIncomingOccurrenceOfSameWeeklyLessonSurvivesCancellation() {
        Lesson math = add("Math", group, monday, 3, 4);
        Proposal incoming = new Proposal("P2", monday.minusWeeks(1),
                List.of(move(math, monday.minusWeeks(1), monday, 7)));
        incoming.approve();
        proposals.save(incoming);
        TimetableMetricsChange change = metrics.compare(proposal(cancel(math))).getFirst();
        assertMetrics(change.getBefore(), 2, 4, 3, 8, 2, 6);
        assertMetrics(change.getAfter(), 1, 2, 7, 8, 0, 2);
    }

    @Test
    void simulationPreservesProposalRepositoriesAndTimetable() {
        Lesson math = add("Math", group, monday, 3, 4);
        Absence absence = new Absence("A1", math.getTeacher(), monday, math.getPeriods());
        absences.save(absence);
        Proposal candidate = proposal(cancel(math));
        proposals.save(candidate);
        assertMetrics(metrics.compare(candidate).getFirst().getAfter(), 0, 0, 0, 0, 0, 0);
        assertMetrics(metrics.calculateAfter(group, monday, candidate), 0, 0, 0, 0, 0, 0);
        assertEquals(ProposalStatus.PENDING, candidate.getStatus());
        assertEquals(List.of(cancel(math)), candidate.getChanges());
        assertEquals(List.of(candidate), proposals.findAll());
        assertSame(candidate, proposals.findById("P1"));
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math), lessons.findAll());
        assertSame(math, lessons.findById("Math"));
        assertTrue(timetable.isUnchanged(source(math, monday)));
        assertMetrics(metrics.calculate(group, monday), 1, 2, 3, 4, 0, 2);
    }

    @Test
    void invalidAndNonPendingProposalsCannotBeSimulated() {
        Lesson math = add("Math", group, monday, 3, 4);
        Proposal duplicate = proposal(cancel(math), cancel(math));
        Proposal decided = proposal(cancel(math));
        decided.reject();
        for (Proposal candidate : List.of(duplicate, decided)) {
            try {
                metrics.compare(candidate);
                fail("Expected invalid proposal to be refused");
            } catch (IllegalArgumentException expected) {
                assertFalse(expected.getMessage().isBlank());
            }
        }
    }
}
