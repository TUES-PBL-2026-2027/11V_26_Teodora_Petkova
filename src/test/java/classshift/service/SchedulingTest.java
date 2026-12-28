package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.*;
import classshift.strategy.SchedulingStrategy;
import classshift.strategy.SubstitutionStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchedulingTest {
    private final LocalDate monday = LocalDate.of(2026, 10, 5);
    private final LocalDate tuesday = monday.plusDays(1);
    private final Teacher maria = new Teacher("T1", "Maria");
    private final Teacher ivan = new Teacher("T2", "Ivan");
    private final Teacher elena = new Teacher("T3", "Elena");
    private final Room room = new Room("R1", "201");
    private final Room lab = new Room("R2", "Lab");
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final SchoolClass other = new SchoolClass("C2", "11A");
    private final Period first = new Period(1);
    private final Period second = new Period(2);
    private final Period third = new Period(3);
    private final List<Period> block = List.of(second, third);
    private final Lesson math = new Lesson("L1", DayOfWeek.MONDAY, maria,
            new Subject("S1", "Math"), group, room, block);
    private final AffectedLesson affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);
    private final ChangeItem move = ChangeItem.move(affected, tuesday, lab, new Period(7));
    private final ChangeItem substitution = ChangeItem.substitute(affected, ivan, monday, room, second);

    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryTeacherRepository teachers = new InMemoryTeacherRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final AffectedLessonService detection = new AffectedLessonService(lessons, proposals);
    private final Clock clock = Clock.fixed(monday.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);
    private final SubstitutionStrategy strategy = new SubstitutionStrategy(teachers, timetable, availability, clock);

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, maria, ivan, elena);
        lessons.save(math);
        teachers.save(maria);
        teachers.save(ivan);
    }

    private void approve(String id, ChangeItem change) {
        Proposal proposal = new Proposal(id, monday.minusDays(3), List.of(change));
        proposal.approve();
        proposals.save(proposal);
    }

    private void addHistory(SchoolClass schoolClass, Room location, Period period) {
        lessons.save(new Lesson("L2", DayOfWeek.MONDAY, ivan, new Subject("S2", "History"),
                schoolClass, location, List.of(period)));
    }

    @Test
    void fullOverlapReturnsOneOccurrence() {
        List<ScheduledLesson> found = detection.findAffectedLessons(new Absence("A", maria, monday, block));
        assertEquals(1, found.size());
        assertSame(math, found.get(0).getLesson());
    }

    @Test
    void partialOverlapKeepsBothPeriods() {
        Absence absence = new Absence("A", maria, monday, List.of(third));
        assertEquals(block, detection.findAffectedLessons(absence).get(0).getPeriods());
    }

    @Test
    void separateAbsencePeriodsDoNotDuplicateLessons() {
        Absence absence = new Absence("A", maria, monday, List.of(first, second, third, new Period(6)));
        assertEquals(1, detection.findAffectedLessons(absence).size());
    }

    @Test
    void nonOverlappingAbsenceIsIgnored() {
        assertTrue(detection.findAffectedLessons(new Absence("A", maria, monday, List.of(first))).isEmpty());
    }

    @Test
    void otherTeacherIsIgnored() {
        assertTrue(detection.findAffectedLessons(new Absence("A", ivan, monday, block)).isEmpty());
    }

    @Test
    void otherDayIsIgnored() {
        assertTrue(detection.findAffectedLessons(new Absence("A", maria, tuesday, block)).isEmpty());
    }

    @Test
    void detectionUsesEffectiveTeacher() {
        approve("P", substitution);
        assertTrue(detection.findAffectedLessons(new Absence("A", maria, monday, block)).isEmpty());
        assertEquals(1, detection.findAffectedLessons(new Absence("B", ivan, monday, block)).size());
    }

    @Test
    void callerAssignsPriorityToOriginalOccurrenceAfterMove() {
        approve("P", move);
        Absence absence = new Absence("A", maria, tuesday, List.of(new Period(8)));
        ScheduledLesson found = detection.findAffectedLessons(absence).get(0);
        assertEquals(tuesday, found.getDate());
        assertEquals(affected, detection.assignPriority(found, LessonPriority.PREFERRED));
        assertEquals(LessonPriority.REQUIRED, detection.assignPriority(found, LessonPriority.REQUIRED).getPriority());
    }

    @Test
    void weeklyTimetableIsSortedByStart() {
        addHistory(other, lab, first);
        List<ScheduledLesson> day = timetable.getTimetable(monday);
        assertEquals(2, day.size());
        assertEquals("L2", day.get(0).getLesson().getId());
        assertSame(math, day.get(1).getLesson());
        assertTrue(timetable.getTimetable(tuesday).isEmpty());
    }

    @Test
    void cancellationOnlyRemovesOneWeek() {
        approve("P", ChangeItem.cancel(affected));
        assertTrue(timetable.getTimetable(monday).isEmpty());
        assertSame(math, timetable.getTimetable(monday.plusWeeks(1)).get(0).getLesson());
    }

    @Test
    void substitutionReplacesOriginalWithoutChangingWeeklyLesson() {
        approve("P", substitution);
        List<ScheduledLesson> day = timetable.getTimetable(monday);
        assertEquals(1, day.size());
        assertEquals(ivan, day.get(0).getTeacher());
        assertSame(math, lessons.findById("L1"));
        assertEquals(maria, math.getTeacher());
        assertEquals(maria, timetable.getTimetable(monday.plusWeeks(1)).get(0).getTeacher());
    }

    @Test
    void moveUsesBothChangeDatesAndPreservesWeeklyEntry() {
        approve("P", move);
        assertTrue(timetable.getTimetable(monday).isEmpty());
        ScheduledLesson moved = timetable.getTimetable(tuesday).get(0);
        assertEquals(monday, moved.getOriginalDate());
        assertEquals(tuesday, moved.getDate());
        assertEquals(lab, moved.getRoom());
        assertEquals(List.of(new Period(7), new Period(8)), moved.getPeriods());
        assertEquals(List.of(math), lessons.findAll());
        assertEquals(room, math.getRoom());
        assertEquals(block, math.getPeriods());
    }

    @Test
    void pendingAndRejectedChangesAreIgnored() {
        proposals.save(new Proposal("P1", monday, List.of(move)));
        Proposal rejected = new Proposal("P2", monday, List.of(substitution));
        rejected.reject();
        proposals.save(rejected);
        assertTrue(timetable.getTimetable(tuesday).isEmpty());
        assertTrue(timetable.isUnchanged(affected));
    }

    @Test
    void cancellationDoesNotRemoveIncomingOccurrenceOfSameLesson() {
        LocalDate next = monday.plusWeeks(1);
        ChangeItem incoming = ChangeItem.move(affected, next, lab, first);
        ChangeItem cancel = ChangeItem.cancel(new AffectedLesson(math, next, LessonPriority.OPTIONAL));
        Proposal combined = new Proposal("P", monday, List.of(incoming, cancel));
        combined.approve();
        proposals.save(combined);
        List<ScheduledLesson> day = timetable.getTimetable(next);
        assertEquals(1, day.size());
        assertEquals(monday, day.get(0).getOriginalDate());
    }

    @Test
    void conflictingApprovalsAreReported() {
        approve("P1", move);
        approve("P2", substitution);
        assertSame(math, timetable.getTimetable(monday.plusWeeks(1)).get(0).getLesson());
        try {
            timetable.getTimetable(tuesday);
            fail("Ambiguous destination");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("L1"));
        }
    }

    @Test
    void teacherIsFreeOutsideLesson() {
        assertTrue(availability.isTeacherAvailable(maria, monday, List.of(first)));
        assertTrue(availability.isTeacherAvailable(ivan, monday, block));
    }

    @Test
    void oneBusyPeriodBlocksTeacher() {
        assertFalse(availability.isTeacherAvailable(maria, monday, List.of(first, second)));
    }

    @Test
    void exclusionNeverHidesAbsence() {
        assertTrue(availability.isTeacherAvailable(maria, monday, block, affected));
        absences.save(new Absence("A", maria, monday, List.of(third)));
        assertFalse(availability.isTeacherAvailable(maria, monday, block, affected));
        assertTrue(availability.isTeacherAvailable(maria, tuesday, block));
    }

    @Test
    void roomConflictCanExcludeOriginal() {
        assertFalse(availability.isRoomAvailable(room, monday, List.of(third)));
        assertTrue(availability.isRoomAvailable(room, monday, block, affected));
    }

    @Test
    void classConflictCanExcludeOriginal() {
        assertFalse(availability.isSchoolClassAvailable(group, monday, block));
        assertTrue(availability.isSchoolClassAvailable(group, monday, block, affected));
    }

    @Test
    void exclusionKeepsUnrelatedLessons() {
        addHistory(group, room, third);
        assertFalse(availability.isRoomAvailable(room, monday, block, affected));
        assertFalse(availability.isSchoolClassAvailable(group, monday, block, affected));
        assertFalse(availability.isTeacherAvailable(ivan, monday, block, affected));
    }

    @Test
    void exclusionKeepsNextWeeksOccurrenceOnSameDayAsMove() {
        LocalDate next = monday.plusWeeks(1);
        approve("P", ChangeItem.move(affected, next, room, new Period(5)));
        assertTrue(availability.isRoomAvailable(room, next, List.of(new Period(5)), affected));
        assertFalse(availability.isRoomAvailable(room, next, block, affected));
        assertFalse(availability.isSchoolClassAvailable(group, next, block, affected));
        assertFalse(availability.isTeacherAvailable(maria, next, block, affected));
    }

    @Test
    void approvedMoveReleasesAndReservesResources() {
        approve("P", move);
        assertTrue(availability.isTeacherAvailable(maria, monday, block));
        assertTrue(availability.isRoomAvailable(room, monday, block));
        assertTrue(availability.isSchoolClassAvailable(group, monday, block));
        List<Period> last = List.of(new Period(8));
        assertFalse(availability.isTeacherAvailable(maria, tuesday, last));
        assertFalse(availability.isRoomAvailable(lab, tuesday, last));
        assertFalse(availability.isSchoolClassAvailable(group, tuesday, last));
    }

    @Test
    void approvedSubstitutionChangesTeacherAvailability() {
        approve("P", substitution);
        assertFalse(availability.isTeacherAvailable(ivan, monday, block));
        assertTrue(availability.isTeacherAvailable(maria, monday, block));
    }

    @Test
    void singleSubstitutePreservesWholeLessonForEveryPriority() {
        for (LessonPriority priority : LessonPriority.values()) {
            List<Proposal> result = strategy.generateProposals(new AffectedLesson(math, monday, priority));
            assertEquals(1, result.size());
            assertEquals(1, result.get(0).getChanges().size());
            ChangeItem change = result.get(0).getChanges().get(0);
            assertEquals(ChangeType.SUBSTITUTE, change.getType());
            assertEquals(ivan, change.getProposedTeacher());
            assertSame(math, change.getLesson());
            assertEquals(math.getSubject(), change.getLesson().getSubject());
            assertEquals(group, change.getLesson().getSchoolClass());
            assertEquals(room, change.getProposedRoom());
            assertEquals(monday, change.getProposedDate());
            assertEquals(block, change.getProposedPeriods());
            assertEquals(priority, change.getPriority());
        }
    }

    @Test
    void multipleSubstitutesHaveDistinctPendingProposals() {
        teachers.save(elena);
        List<Proposal> result = strategy.generateProposals(affected);
        assertEquals(2, result.size());
        assertNotEquals(result.get(0).getId(), result.get(1).getId());
        assertEquals(ivan, result.get(0).getChanges().get(0).getProposedTeacher());
        assertEquals(elena, result.get(1).getChanges().get(0).getProposedTeacher());
        for (Proposal proposal : result) {
            assertEquals(ProposalStatus.PENDING, proposal.getStatus());
        }
    }

    @Test
    void originalTeacherIsExcludedEvenWithoutRegisteredAbsence() {
        absences.save(new Absence("A", ivan, monday, block));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void historyTeacherCanCoverMath() {
        addHistory(other, lab, first);
        Proposal proposal = strategy.generateProposals(affected).get(0);
        assertEquals(ivan, proposal.getChanges().get(0).getProposedTeacher());
    }

    @Test
    void partialLessonAndAbsenceConflictsLeaveNoCandidate() {
        teachers.save(elena);
        addHistory(other, lab, third);
        absences.save(new Absence("A", elena, monday, List.of(second)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void roomConflictBlocksEvenFreeCandidate() {
        teachers.save(elena);
        addHistory(other, room, third);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void classConflictBlocksEvenFreeCandidate() {
        teachers.save(elena);
        addHistory(group, lab, third);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void generationDoesNotSaveOrApply() {
        Absence absence = new Absence("A", maria, monday, List.of(second));
        absences.save(absence);
        assertEquals(1, strategy.generateProposals(affected).size());
        assertTrue(proposals.findAll().isEmpty());
        assertEquals(List.of(maria, ivan), teachers.findAll());
        assertEquals(List.of(absence), absences.findAll());
        assertSame(math, lessons.findById("L1"));
        assertTrue(timetable.isUnchanged(affected));
    }

    @Test
    void alreadySubstitutedOccurrenceCannotBeSubstitutedAgain() {
        teachers.save(elena);
        approve("P", substitution);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void movedOccurrenceCannotBeSubstitutedAtOldTime() {
        approve("P", move);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void cancelledOccurrenceCannotBeSubstituted() {
        approve("P", ChangeItem.cancel(affected));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void changedWeeklyEntryWithSameIdInvalidatesOldInput() {
        lessons.save(new Lesson("L1", DayOfWeek.MONDAY, maria, math.getSubject(), group, lab, block));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    private static class TestStrategy implements SchedulingStrategy {
        @Override
        public List<Proposal> generateProposals(AffectedLesson affected) {
            Lesson lesson = affected.getLesson();
            ChangeItem change = ChangeItem.move(affected, affected.getOriginalDate(), lesson.getRoom(), new Period(5));
            return List.of(new Proposal("Test", affected.getOriginalDate(), List.of(change)));
        }
    }

    @Test
    void generatorCombinesDifferentStrategiesInOrder() {
        ProposalGenerator generator = new ProposalGenerator(List.of(new TestStrategy(), strategy), validator, clock);
        List<Proposal> result = generator.generateProposals(affected);
        assertEquals(2, result.size());
        assertEquals("Test", result.get(0).getId());
        assertEquals(ChangeType.SUBSTITUTE, result.get(1).getChanges().get(0).getType());
    }

    @Test
    void generatorAcceptsEmptyStrategyList() {
        assertTrue(new ProposalGenerator(List.of(), validator, clock).generateProposals(affected).isEmpty());
    }
}
