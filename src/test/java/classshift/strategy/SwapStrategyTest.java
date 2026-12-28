package classshift.strategy;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
import classshift.repository.memory.InMemoryTeacherAvailabilityRepository;
import classshift.service.AvailabilityService;
import classshift.service.ProposalValidator;
import classshift.service.TimetableService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SwapStrategyTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final Teacher maria = new Teacher("T1", "Maria");
    private final Teacher ivan = new Teacher("T2", "Ivan");
    private final Teacher elena = new Teacher("T3", "Elena");
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final SchoolClass other = new SchoolClass("C2", "11A");
    private final Room room = new Room("R1", "201");
    private final Room lab = new Room("R2", "Lab");
    private final Room hall = new Room("R3", "Hall");
    private final List<Period> early = List.of(new Period(1), new Period(2));
    private final List<Period> late = List.of(new Period(7), new Period(8));
    private final Lesson math = new Lesson("L1", monday.getDayOfWeek(), maria, new Subject("S1", "Math"),
            group, room, early);
    private final Lesson biology = new Lesson("L2", monday.getDayOfWeek(), ivan, new Subject("S2", "Biology"),
            group, lab, late);
    private final AffectedLesson affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);

    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final LocalDate tuesday = monday.plusDays(1);
    private final LocalDate friday = monday.plusDays(4);
    private final SchedulingStrategy strategy = strategyOn(monday);

    private SwapStrategy strategyOn(LocalDate today) {
        ZoneId zone = ZoneId.of("Europe/Sofia");
        Clock clock = Clock.fixed(today.atStartOfDay(zone).toInstant(), zone);
        return new SwapStrategy(timetable, new ProposalValidator(timetable, availability), clock);
    }

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, maria, ivan, elena);
        lessons.save(math);
    }

    private Lesson addHistory(Teacher teacher, SchoolClass schoolClass, Room location, List<Period> periods) {
        Lesson history = new Lesson("L3", monday.getDayOfWeek(), teacher, new Subject("S3", "History"),
                schoolClass, location, periods);
        lessons.save(history);
        return history;
    }

    private void approve(String id, ChangeItem change) {
        Proposal approved = new Proposal(id, monday.minusDays(1), List.of(change));
        approved.approve();
        proposals.save(approved);
    }

    private void assertMove(ChangeItem move, Lesson original, List<Period> destination, LessonPriority priority) {
        assertEquals(ChangeType.MOVE, move.getType());
        assertSame(original, move.getLesson());
        assertEquals(original.getTeacher(), move.getProposedTeacher());
        assertEquals(original.getRoom(), move.getProposedRoom());
        assertEquals(monday, move.getOriginalDate());
        assertEquals(monday, move.getProposedDate());
        assertEquals(destination, move.getProposedPeriods());
        assertEquals(priority, move.getPriority());
    }

    @Test
    void swapsBothDoubleLessonsInOnePendingProposalForEachPriority() {
        lessons.save(biology);
        absences.save(new Absence("A1", maria, monday, early));
        for (LessonPriority priority : LessonPriority.values()) {
            List<Proposal> swaps = strategy.generateProposals(new AffectedLesson(math, monday, priority));
            assertEquals(1, swaps.size());
            Proposal swap = swaps.get(0);
            assertEquals(ProposalStatus.PENDING, swap.getStatus());
            assertEquals(2, swap.getChanges().size());
            assertMove(swap.getChanges().get(0), math, late, priority);
            assertMove(swap.getChanges().get(1), biology, early, LessonPriority.REQUIRED);
        }
    }

    @Test
    void returnsOneAlternativePerValidCandidate() {
        lessons.save(biology);
        Lesson history = addHistory(elena, group, hall, List.of(new Period(3), new Period(4)));
        List<Proposal> swaps = strategy.generateProposals(affected);
        assertEquals(2, swaps.size());
        assertEquals(history, swaps.get(0).getChanges().get(1).getLesson());
        assertEquals(biology, swaps.get(1).getChanges().get(1).getLesson());
    }

    @Test
    void cannotSwapWithItself() {
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesDifferentClass() {
        addHistory(elena, other, hall, late);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesDifferentDuration() {
        addHistory(elena, group, hall, List.of(new Period(4)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesPartiallyOverlappingLessons() {
        addHistory(elena, group, hall, List.of(new Period(2), new Period(3)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesAnotherLessonInTheSamePeriods() {
        addHistory(elena, group, hall, early);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void absenceInLastDestinationPeriodBlocksSwap() {
        lessons.save(biology);
        absences.save(new Absence("A1", maria, monday, List.of(new Period(8))));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void candidateTeacherAbsentInOriginalSlot() {
        lessons.save(biology);
        absences.save(new Absence("A1", ivan, monday, early));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void candidateTeacherBusyWithAnotherClass() {
        lessons.save(biology);
        addHistory(ivan, other, hall, early);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void originalRoomBusyAtDestination() {
        lessons.save(biology);
        addHistory(elena, other, room, late);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void candidateRoomBusyInOriginalSlot() {
        lessons.save(biology);
        addHistory(elena, other, lab, early);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesSubstitutedCandidate() {
        lessons.save(biology);
        AffectedLesson partner = new AffectedLesson(biology, monday, LessonPriority.PREFERRED);
        approve("P1", ChangeItem.substitute(partner, elena, monday, lab, new Period(7)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void rejectsAlreadyMovedSource() {
        lessons.save(biology);
        approve("P1", ChangeItem.move(affected, monday, room, new Period(3)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void rejectsStaleInputAfterWeeklyRoomChange() {
        lessons.save(biology);
        lessons.save(new Lesson(math.getId(), monday.getDayOfWeek(), maria, math.getSubject(), group, hall, early));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void approvedMoveReservesDestinationRoom() {
        lessons.save(biology);
        Lesson history = addHistory(elena, other, room, List.of(new Period(4)));
        assertEquals(1, strategy.generateProposals(affected).size());
        AffectedLesson moved = new AffectedLesson(history, monday, LessonPriority.PREFERRED);
        approve("P1", ChangeItem.move(moved, monday, room, new Period(8)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void conflictingApprovalsLeaveNoReliableSwap() {
        lessons.save(biology);
        approve("P1", ChangeItem.move(affected, monday, room, new Period(3)));
        approve("P2", ChangeItem.move(affected, monday, room, new Period(5)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void generationDoesNotSaveOrApplyChanges() {
        lessons.save(biology);
        Absence absence = new Absence("A1", maria, monday, early);
        absences.save(absence);
        assertEquals(1, strategy.generateProposals(affected).size());
        assertTrue(proposals.findAll().isEmpty());
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math, biology), lessons.findAll());
        assertEquals(early, lessons.findById("L1").getPeriods());
        assertEquals(late, lessons.findById("L2").getPeriods());
    }

    private Lesson addBiology(String id, LocalDate date, SchoolClass schoolClass, List<Period> periods) {
        Lesson lesson = new Lesson(id, date.getDayOfWeek(), ivan, biology.getSubject(), schoolClass, lab, periods);
        lessons.save(lesson);
        return lesson;
    }

    private Lesson addBlocker(LocalDate date, Teacher teacher, Room location, int period) {
        Lesson blocker = new Lesson("L4", date.getDayOfWeek(), teacher, math.getSubject(), other, location,
                List.of(new Period(period)));
        lessons.save(blocker);
        return blocker;
    }

    private int periodChange(Proposal swap, LocalDate date) {
        int change = 0;
        for (ChangeItem move : swap.getChanges()) {
            if (move.getOriginalDate().equals(date)) {
                change -= move.getLesson().getPeriods().size();
            }
            if (move.getProposedDate().equals(date)) {
                change += move.getProposedPeriods().size();
            }
        }
        return change;
    }

    @Test
    void crossDateSwapPreservesBothLessonsAndDailyPeriodCounts() {
        Lesson partner = addBiology("Tue", tuesday, group, late);
        LocalDate today = monday.minusDays(2);
        List<Proposal> swaps = strategyOn(today).generateProposals(affected);
        assertEquals(1, swaps.size());
        Proposal swap = swaps.get(0);
        assertEquals(today, swap.getDate());
        assertEquals(ProposalStatus.PENDING, swap.getStatus());
        AffectedLesson candidate = new AffectedLesson(partner, tuesday, LessonPriority.REQUIRED);
        assertEquals(List.of(ChangeItem.move(affected, tuesday, room, new Period(7)),
                ChangeItem.move(candidate, monday, lab, new Period(1))), swap.getChanges());
        assertSame(math, swap.getChanges().get(0).getLesson());
        assertSame(partner, swap.getChanges().get(1).getLesson());
        assertEquals(0, periodChange(swap, monday));
        assertEquals(0, periodChange(swap, tuesday));
    }

    @Test
    void fullDayAbsenceAllowsSamePeriodNumbersOnAnotherDay() {
        lessons.save(biology);
        addBiology("Tue", tuesday, group, early);
        absences.save(new Absence("A1", maria, monday, List.of(new Period(1), new Period(2),
                new Period(3), new Period(4), new Period(5), new Period(6), new Period(7), new Period(8))));
        List<Proposal> swaps = strategy.generateProposals(affected);
        assertEquals(1, swaps.size());
        assertEquals(tuesday, swaps.get(0).getChanges().get(0).getProposedDate());
    }

    @Test
    void returnsSameDayAndLaterAlternativesOnceEachThroughFriday() {
        lessons.save(biology);
        Lesson tue = addBiology("Tue", tuesday, group, early);
        Lesson fri = addBiology("Fri", friday, group, late);
        List<Proposal> swaps = strategy.generateProposals(affected);
        assertEquals(3, swaps.size());
        assertEquals(biology, swaps.get(0).getChanges().get(1).getLesson());
        assertEquals(tue, swaps.get(1).getChanges().get(1).getLesson());
        assertEquals(fri, swaps.get(2).getChanges().get(1).getLesson());
        assertEquals(friday, swaps.get(2).getChanges().get(0).getProposedDate());
    }

    @Test
    void destinationAbsenceBlocksOnlyThatDate() {
        addBiology("Tue", tuesday, group, late);
        addBiology("Fri", friday, group, late);
        absences.save(new Absence("A1", maria, tuesday, List.of(new Period(8))));
        List<Proposal> swaps = strategy.generateProposals(affected);
        assertEquals(1, swaps.size());
        assertEquals(friday, swaps.get(0).getChanges().get(0).getProposedDate());
    }

    @Test
    void partnerAbsentOnOriginalDate() {
        addBiology("Tue", tuesday, group, late);
        absences.save(new Absence("A1", ivan, monday, early));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void partnerBusyOnOriginalDate() {
        addBiology("Tue", tuesday, group, late);
        addBlocker(monday, ivan, hall, 2);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void roomConflictOnLaterDate() {
        addBiology("Tue", tuesday, group, late);
        addBlocker(tuesday, elena, room, 8);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void roomConflictOnOriginalDate() {
        addBiology("Tue", tuesday, group, late);
        addBlocker(monday, elena, lab, 2);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void approvedIncomingMoveBlocksLaterDate() {
        addBiology("Tue", tuesday, group, late);
        Lesson blocker = addBlocker(monday, elena, room, 4);
        AffectedLesson moved = new AffectedLesson(blocker, monday, LessonPriority.PREFERRED);
        approve("P1", ChangeItem.move(moved, tuesday, room, new Period(8)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void approvedIncomingMoveBlocksReturnToOriginalDate() {
        addBiology("Tue", tuesday, group, late);
        Lesson blocker = addBlocker(tuesday, elena, lab, 4);
        AffectedLesson moved = new AffectedLesson(blocker, tuesday, LessonPriority.PREFERRED);
        approve("P1", ChangeItem.move(moved, monday, lab, new Period(2)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void skipsAlreadySubstitutedLaterLesson() {
        Lesson partner = addBiology("Tue", tuesday, group, late);
        AffectedLesson changed = new AffectedLesson(partner, tuesday, LessonPriority.PREFERRED);
        approve("P1", ChangeItem.substitute(changed, elena, tuesday, lab, new Period(7)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesDifferentDurationOnLaterDate() {
        addBiology("Tue", tuesday, group, List.of(new Period(4)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void excludesDifferentClassOnLaterDate() {
        addBiology("Tue", tuesday, other, late);
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void pastOriginalDateRulesOutEvenFuturePartners() {
        lessons.save(biology);
        addBiology("Fri", friday, group, late);
        assertTrue(strategyOn(tuesday).generateProposals(affected).isEmpty());
    }

    @Test
    void fridayCannotSwapWithEarlierWeekdaysOrNextWeeksMonday() {
        Lesson source = addBiology("Fri", friday, group, late);
        AffectedLesson fridayLesson = new AffectedLesson(source, friday, LessonPriority.OPTIONAL);
        assertTrue(strategy.generateProposals(fridayLesson).isEmpty());
    }

    @Test
    void weekendsAreExcludedAsDestinationsAndSources() {
        LocalDate saturday = friday.plusDays(1);
        Lesson weekend = addBiology("Sat", saturday, group, late);
        addBiology("SatEarly", saturday, group, early);
        addBiology("Sun", friday.plusDays(2), group, late);
        assertTrue(strategy.generateProposals(affected).isEmpty());
        assertTrue(strategy.generateProposals(new AffectedLesson(weekend, saturday, LessonPriority.PREFERRED))
                .isEmpty());
    }

    @Test
    void crossDateGenerationLeavesRepositoriesAndWeeklyScheduleUntouched() {
        Lesson partner = addBiology("Tue", tuesday, group, late);
        Absence absence = new Absence("A1", maria, monday, early);
        absences.save(absence);
        Lesson blocker = addBlocker(tuesday, elena, room, 8);
        AffectedLesson moved = new AffectedLesson(blocker, tuesday, LessonPriority.PREFERRED);
        approve("P1", ChangeItem.move(moved, tuesday, room, new Period(5)));
        Proposal approved = proposals.findById("P1");

        assertEquals(1, strategy.generateProposals(affected).size());
        assertEquals(List.of(approved), proposals.findAll());
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math, partner, blocker), lessons.findAll());
        assertSame(math, lessons.findById("L1"));
        assertSame(partner, lessons.findById("Tue"));
        assertEquals(early, timetable.getTimetable(monday).get(0).getPeriods());
        assertEquals(late, timetable.getTimetable(tuesday).get(1).getPeriods());
        assertEquals(List.of(new Period(8)), lessons.findById("L4").getPeriods());
    }
}
