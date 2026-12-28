package classshift.strategy;

import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
import classshift.service.ProposalValidator;
import classshift.service.TimetableService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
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
    private final SchedulingStrategy strategy = new SwapStrategy(timetable, new ProposalValidator(timetable, absences));

    @BeforeEach
    void setUp() {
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
}
