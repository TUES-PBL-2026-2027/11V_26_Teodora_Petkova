package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
import classshift.repository.memory.InMemoryTeacherAvailabilityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProposalScoringServiceTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);
    private final TimetableMetricsService metrics = new TimetableMetricsService(timetable, validator);
    private final ProposalScoringService scoring = new ProposalScoringService(metrics, validator);
    private final Lesson first = lesson("English", group, monday, 1);
    private final Lesson math = lesson("Math", group, monday, 3);
    private final Lesson last = lesson("History", group, monday, 5);
    private final Teacher substitute = new Teacher("T1", "Ivan");

    private Lesson lesson(String id, SchoolClass schoolClass, LocalDate date, int start) {
        Teacher teacher = new Teacher("T" + id, id);
        WorkingWeek.configure(workingHours, teacher);
        return new Lesson(id, date.getDayOfWeek(), teacher, new Subject("S" + id, id),
                schoolClass, new Room("R" + id, id), List.of(new Period(start), new Period(start + 1)));
    }

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, substitute);
        lessons.save(first);
        lessons.save(math);
        lessons.save(last);
    }

    private Proposal proposal(ChangeItem... changes) {
        return new Proposal("P1", monday, List.of(changes));
    }

    private ChangeItem cancel(LessonPriority priority) {
        return ChangeItem.cancel(new AffectedLesson(math, monday, priority));
    }

    private ChangeItem move(Lesson lesson, LocalDate from, LocalDate to, int start) {
        AffectedLesson source = new AffectedLesson(lesson, from, LessonPriority.REQUIRED);
        return ChangeItem.move(source, to, lesson.getRoom(), new Period(start));
    }

    private Proposal compact(LessonPriority priority) {
        return proposal(cancel(priority), move(last, monday, monday, 3));
    }

    private Proposal cover(LessonPriority priority) {
        AffectedLesson source = new AffectedLesson(math, monday, priority);
        return proposal(ChangeItem.substitute(source, substitute, monday, math.getRoom(), new Period(3)));
    }

    private void assertInvalid(Proposal candidate) {
        try {
            scoring.score(candidate);
            fail("Invalid proposals must have no score");
        } catch (IllegalArgumentException expected) {
            assertFalse(expected.getMessage().isBlank());
        }
    }

    @Test
    void requiredCancellationIsBlockedBeforeScoring() {
        try {
            cancel(LessonPriority.REQUIRED);
            fail("Required cancellation should not be constructible");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("required"));
        }
    }

    @Test
    void priorityPenaltyAppliesOncePerCancelledLesson() {
        ProposalScore preferred = scoring.score(proposal(cancel(LessonPriority.PREFERRED)));
        ProposalScore optional = scoring.score(proposal(cancel(LessonPriority.OPTIONAL)));
        assertEquals(100, preferred.getCancellationPenalty());
        assertEquals(0, optional.getCancellationPenalty());
        assertEquals(60, preferred.getInternalGapPenalty());
        assertEquals(5, preferred.getChangedOccurrencePenalty());
        assertEquals(165, preferred.getTotalPenalty());
        assertEquals(65, optional.getTotalPenalty());
    }

    @Test
    void optionalCompactionImprovesTimetableAndBeatsSubstitution() {
        ProposalScore simple = scoring.score(proposal(cancel(LessonPriority.OPTIONAL)));
        ProposalScore compacted = scoring.score(compact(LessonPriority.OPTIONAL));
        ProposalScore covered = scoring.score(cover(LessonPriority.OPTIONAL));
        assertEquals(0, compacted.getCancellationPenalty());
        assertEquals(0, compacted.getInternalGapPenalty());
        assertEquals(0, compacted.getDayExtensionPenalty());
        assertEquals(-6, compacted.getDaySpanPenalty());
        assertEquals(10, compacted.getChangedOccurrencePenalty());
        assertEquals(0, compacted.getSubstitutionPenalty());
        assertEquals(0, compacted.getCrossDateMovePenalty());
        assertEquals(4, compacted.getTotalPenalty());
        assertTrue(compacted.getTimetablePenalty() < simple.getTimetablePenalty());
        assertTrue(compacted.getTotalPenalty() < covered.getTotalPenalty());
    }

    @Test
    void preferredLessonPreservationBeatsCompaction() {
        ProposalScore compacted = scoring.score(compact(LessonPriority.PREFERRED));
        ProposalScore preserved = scoring.score(cover(LessonPriority.PREFERRED));
        assertEquals(104, compacted.getTotalPenalty());
        assertTrue(preserved.getTotalPenalty() < compacted.getTotalPenalty());
    }

    @Test
    void substitutionAddsFivePointsToOneChangedOccurrence() {
        ProposalScore score = scoring.score(cover(LessonPriority.REQUIRED));
        assertEquals(5, score.getSubstitutionPenalty());
        assertEquals(5, score.getChangedOccurrencePenalty());
        assertEquals(0, score.getTimetablePenalty());
        assertEquals(10, score.getTotalPenalty());
    }

    @Test
    void sameDaySwapCountsTwoMovesWithoutEducationalOrCrossDatePenalty() {
        ProposalScore score = scoring.score(proposal(move(math, monday, monday, 5), move(last, monday, monday, 3)));
        assertEquals(0, score.getCancellationPenalty());
        assertEquals(0, score.getCrossDateMovePenalty());
        assertEquals(10, score.getChangedOccurrencePenalty());
        assertEquals(10, score.getTotalPenalty());
    }

    @Test
    void crossDateSwapCountsBothMovesAndIgnoresUnchangedExtraDayGaps() {
        Lesson partner = lesson("Biology", group, tuesday, 5);
        lessons.save(partner);
        Proposal swap = proposal(move(math, monday, tuesday, 5), move(partner, tuesday, monday, 3));
        ProposalScore initial = scoring.score(swap);
        lessons.save(lesson("OOP", group, tuesday, 1));
        ProposalScore score = scoring.score(swap);
        assertEquals(2, metrics.calculate(group, tuesday).getInternalGapCount());
        assertEquals(0, score.getTimetablePenalty());
        assertEquals(20, score.getCrossDateMovePenalty());
        assertEquals(10, score.getChangedOccurrencePenalty());
        assertEquals(30, score.getTotalPenalty());
        assertEquals(initial.getTotalPenalty(), score.getTotalPenalty());
    }

    @Test
    void shorterSourceDayDoesNotOffsetDestinationExtension() {
        lessons.save(lesson("Biology", group, tuesday, 1));
        ProposalScore score = scoring.score(proposal(move(last, monday, tuesday, 3)));
        assertEquals(0, score.getDaySpanPenalty());
        assertEquals(50, score.getDayExtensionPenalty());
        assertEquals(0, score.getInternalGapPenalty());
        assertEquals(10, score.getCrossDateMovePenalty());
        assertEquals(65, score.getTotalPenalty());
    }

    @Test
    void changesAcrossClassesUseSeparateDailyBaselines() {
        Lesson other = lesson("Biology", new SchoolClass("C2", "11A"), monday, 1);
        lessons.save(other);
        lessons.save(lesson("OOP", other.getSchoolClass(), monday, 3));
        ProposalScore score = scoring.score(proposal(cancel(LessonPriority.OPTIONAL),
                move(other, monday, monday, 7)));
        // The first class gains two gaps. The other gains two gaps and two periods of span.
        assertEquals(120, score.getInternalGapPenalty());
        assertEquals(50, score.getDayExtensionPenalty());
        assertEquals(6, score.getDaySpanPenalty());
        assertEquals(10, score.getChangedOccurrencePenalty());
        assertEquals(186, score.getTotalPenalty());
    }

    @Test
    void fillingGapFromApprovedChangeCanProduceNegativeTotal() {
        Proposal approved = new Proposal("P2", monday, List.of(move(last, monday, monday, 7)));
        approved.approve();
        proposals.save(approved);
        ProposalScore score = scoring.score(proposal(move(first, monday, monday, 5)));
        assertEquals(-60, score.getInternalGapPenalty());
        assertEquals(-6, score.getDaySpanPenalty());
        assertEquals(0, score.getDayExtensionPenalty());
        assertEquals(-61, score.getTotalPenalty());
    }

    @Test
    void conflictsAbsencesAndDuplicateTargetsHaveNoScore() {
        assertInvalid(proposal(move(first, monday, monday, 3)));
        assertInvalid(proposal(cancel(LessonPriority.PREFERRED), cancel(LessonPriority.OPTIONAL)));
        absences.save(new Absence("A1", substitute, monday, List.of(new Period(4))));
        assertInvalid(cover(LessonPriority.PREFERRED));
    }

    @Test
    void decidedProposalsHaveNoScore() {
        Proposal approved = compact(LessonPriority.PREFERRED);
        approved.approve();
        Proposal rejected = cover(LessonPriority.OPTIONAL);
        rejected.reject();
        assertInvalid(approved);
        assertInvalid(rejected);
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
        assertEquals(ProposalStatus.REJECTED, rejected.getStatus());
    }

    @Test
    void repeatedScoringPreservesPendingProposalAndStoredData() {
        Absence absence = new Absence("A1", math.getTeacher(), monday, math.getPeriods());
        absences.save(absence);
        Proposal candidate = compact(LessonPriority.OPTIONAL);
        proposals.save(candidate);
        assertEquals(4, scoring.score(candidate).getTotalPenalty());
        assertEquals(4, scoring.score(candidate).getTotalPenalty());
        assertEquals(ProposalStatus.PENDING, candidate.getStatus());
        assertEquals(List.of(cancel(LessonPriority.OPTIONAL), move(last, monday, monday, 3)), candidate.getChanges());
        assertEquals(List.of(candidate), proposals.findAll());
        assertSame(candidate, proposals.findById("P1"));
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(first, math, last), lessons.findAll());
        assertEquals(6, metrics.calculate(group, monday).getOccupiedPeriodCount());
        for (Lesson lesson : lessons.findAll()) {
            assertTrue(timetable.isUnchanged(new AffectedLesson(lesson, monday, LessonPriority.PREFERRED)));
        }
    }
}
