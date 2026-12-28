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

class CancellationStrategyTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final List<Period> periods = List.of(new Period(3), new Period(4));
    private final Lesson math = new Lesson("L1", monday.getDayOfWeek(), new Teacher("T1", "Maria"),
            new Subject("S1", "Math"), new SchoolClass("C1", "11V"), new Room("R1", "201"), periods);
    private final AffectedLesson affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);

    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);
    private final ZoneId zone = ZoneId.of("Europe/Sofia");
    private final Clock clock = Clock.fixed(monday.atStartOfDay(zone).toInstant(), zone);
    private final SchedulingStrategy strategy = new CancellationStrategy(timetable, validator, clock);

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, math.getTeacher());
        lessons.save(math);
    }

    private void approve(String id, ChangeItem change) {
        Proposal approved = new Proposal(id, monday.minusDays(1), List.of(change));
        approved.approve();
        proposals.save(approved);
    }

    @Test
    void rejectsRequiredLesson() {
        AffectedLesson required = new AffectedLesson(math, monday, LessonPriority.REQUIRED);
        assertTrue(strategy.generateProposals(required).isEmpty());
    }

    @Test
    void cancelsTodaysPreferredDoubleLessonInOnePendingChange() {
        List<Proposal> results = strategy.generateProposals(affected);
        assertEquals(1, results.size());
        Proposal proposal = results.get(0);
        assertEquals(ProposalStatus.PENDING, proposal.getStatus());
        assertEquals(1, proposal.getChanges().size());
        ChangeItem change = proposal.getChanges().get(0);
        assertEquals(ChangeType.CANCEL, change.getType());
        assertSame(math, change.getLesson());
        assertEquals(periods, change.getLesson().getPeriods());
        assertEquals(monday, change.getOriginalDate());
        assertEquals(LessonPriority.PREFERRED, change.getPriority());
        assertNull(change.getProposedDate());
        assertTrue(change.getProposedPeriods().isEmpty());
    }

    @Test
    void preservesOptionalPriorityAndDistinguishesCreationDateFromLessonDate() {
        AffectedLesson nextWeek = new AffectedLesson(math, monday.plusWeeks(1), LessonPriority.OPTIONAL);
        List<Proposal> results = strategy.generateProposals(nextWeek);
        assertEquals(1, results.size());
        assertEquals(monday, results.get(0).getDate());
        assertEquals(List.of(ChangeItem.cancel(nextWeek)), results.get(0).getChanges());
    }

    @Test
    void rejectsPastOccurrence() {
        AffectedLesson past = new AffectedLesson(math, monday.minusWeeks(1), LessonPriority.OPTIONAL);
        assertTrue(strategy.generateProposals(past).isEmpty());
    }

    @Test
    void rejectsMissingLesson() {
        Lesson missing = new Lesson("L2", monday.getDayOfWeek(), math.getTeacher(), math.getSubject(),
                math.getSchoolClass(), math.getRoom(), List.of(new Period(5)));
        assertTrue(strategy.generateProposals(new AffectedLesson(missing, monday, LessonPriority.OPTIONAL)).isEmpty());
    }

    @Test
    void rejectsStaleInputAfterWeeklyRoomChange() {
        lessons.save(new Lesson(math.getId(), monday.getDayOfWeek(), math.getTeacher(), math.getSubject(),
                math.getSchoolClass(), new Room("R2", "202"), periods));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void rejectsAlreadyMovedOccurrence() {
        approve("P1", ChangeItem.move(affected, monday, math.getRoom(), new Period(5)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void rejectsAlreadySubstitutedOccurrence() {
        approve("P1", ChangeItem.substitute(affected, new Teacher("T2", "Ivan"), monday, math.getRoom(),
                periods.get(0)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void approvedCancellationOnlyBlocksThatDate() {
        approve("P1", ChangeItem.cancel(affected));
        assertTrue(strategy.generateProposals(affected).isEmpty());
        AffectedLesson nextWeek = new AffectedLesson(math, monday.plusWeeks(1), LessonPriority.PREFERRED);
        assertEquals(1, strategy.generateProposals(nextWeek).size());
    }

    @Test
    void rejectsConflictingApprovalsWithoutThrowing() {
        approve("P1", ChangeItem.cancel(affected));
        approve("P2", ChangeItem.move(affected, monday, math.getRoom(), new Period(5)));
        assertTrue(strategy.generateProposals(affected).isEmpty());
    }

    @Test
    void generationLeavesRepositoriesAndRecurringTimetableUntouched() {
        Absence absence = new Absence("A1", math.getTeacher(), monday, periods);
        absences.save(absence);

        assertEquals(1, strategy.generateProposals(affected).size());
        assertTrue(proposals.findAll().isEmpty());
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math), lessons.findAll());
        assertSame(math, lessons.findById(math.getId()));
        for (LocalDate date : List.of(monday, monday.plusWeeks(1))) {
            List<ScheduledLesson> day = timetable.getTimetable(date);
            assertEquals(1, day.size());
            assertSame(math, day.get(0).getLesson());
            assertEquals(periods, day.get(0).getPeriods());
            assertFalse(day.get(0).isChanged());
        }
    }

    private Lesson addLesson(String id, int start, int duration) {
        List<Period> slots = List.of(new Period(start));
        if (duration == 2) {
            slots = List.of(new Period(start), new Period(start + 1));
        }
        Lesson lesson = new Lesson(id, monday.getDayOfWeek(), new Teacher("T" + id, id),
                new Subject("S" + id, id), math.getSchoolClass(), new Room("R" + id, id), slots);
        WorkingWeek.configure(workingHours, lesson.getTeacher());
        lessons.save(lesson);
        return lesson;
    }

    private void addOtherClass(Teacher teacher, Room room) {
        lessons.save(new Lesson("Other", monday.getDayOfWeek(), teacher, math.getSubject(),
                new SchoolClass("C2", "11A"), room, List.of(new Period(4))));
    }

    private void assertCancellationOnly(AffectedLesson source) {
        List<Proposal> results = strategy.generateProposals(source);
        assertEquals(1, results.size());
        assertEquals(List.of(ChangeItem.cancel(source)), results.getFirst().getChanges());
    }

    private void assertCompaction(Proposal proposal, Lesson moved) {
        assertEquals(ProposalStatus.PENDING, proposal.getStatus());
        assertEquals(monday, proposal.getDate());
        AffectedLesson source = new AffectedLesson(moved, monday, LessonPriority.REQUIRED);
        assertEquals(List.of(ChangeItem.cancel(affected),
                ChangeItem.move(source, monday, moved.getRoom(), periods.getFirst())), proposal.getChanges());
        ChangeItem move = proposal.getChanges().getLast();
        assertSame(moved, move.getLesson());
        assertEquals(periods, move.getProposedPeriods());
        assertTrue(validator.validate(proposal).isValid());
    }

    private void assertOnlyMove(Lesson moved) {
        List<Proposal> results = strategy.generateProposals(affected);
        assertEquals(2, results.size());
        assertEquals(List.of(ChangeItem.cancel(affected)), results.getFirst().getChanges());
        assertCompaction(results.getLast(), moved);
    }

    // Preview a copy in an isolated repository. The generated proposal stays pending.
    private List<ScheduledLesson> preview(Proposal proposal) {
        InMemoryProposalRepository copies = new InMemoryProposalRepository();
        Proposal copy = new Proposal("Preview", monday, proposal.getChanges());
        copy.approve();
        copies.save(copy);
        return new TimetableService(lessons, copies).getTimetable(monday);
    }

    private void assertDay(List<ScheduledLesson> day, int start, int end, int gaps) {
        assertEquals(start, day.getFirst().getPeriods().getFirst().getNumber());
        assertEquals(end, day.getLast().getPeriods().getLast().getNumber());
        int count = 0;
        for (ScheduledLesson lesson : day) {
            count += lesson.getPeriods().size();
        }
        assertEquals(gaps, end - start + 1 - count);
    }

    @Test
    void offersBothDistinctAlternativesAndPreservesEveryOtherLesson() {
        Lesson english = addLesson("English", 1, 2);
        Lesson oop = addLesson("OOP", 5, 2);
        Lesson bulgarian = addLesson("Bulgarian", 7, 2);

        List<Proposal> results = strategy.generateProposals(affected);
        assertEquals(3, results.size());
        assertEquals(List.of(ChangeItem.cancel(affected)), results.getFirst().getChanges());
        assertDay(preview(results.getFirst()), 1, 8, 2);
        assertCompaction(results.get(1), bulgarian);
        assertCompaction(results.get(2), english);

        List<ScheduledLesson> early = preview(results.get(1));
        assertDay(early, 1, 6, 0);
        assertEquals(3, early.size());
        assertSame(english, early.getFirst().getLesson());
        assertFalse(early.getFirst().isChanged());
        assertSame(bulgarian, early.get(1).getLesson());
        assertSame(oop, early.getLast().getLesson());
        assertFalse(early.getLast().isChanged());

        List<ScheduledLesson> late = preview(results.get(2));
        assertDay(late, 3, 8, 0);
        assertEquals(3, late.size());
        assertSame(english, late.getFirst().getLesson());
        assertSame(oop, late.get(1).getLesson());
        assertFalse(late.get(1).isChanged());
        assertSame(bulgarian, late.getLast().getLesson());
        assertFalse(late.getLast().isChanged());
    }

    @Test
    void existingGapsAreCountedOnlyInsideEachResultingDay() {
        addLesson("English", 1, 2);
        addLesson("Bulgarian", 7, 2);
        List<Proposal> results = strategy.generateProposals(affected);
        assertEquals(3, results.size());
        assertDay(preview(results.getFirst()), 1, 8, 4);
        assertDay(preview(results.get(1)), 1, 4, 0);
        assertDay(preview(results.get(2)), 3, 8, 2);
    }

    @Test
    void cancellingFirstLessonDoesNotFillAnUnrelatedGap() {
        addLesson("OOP", 5, 1);
        addLesson("Bulgarian", 7, 2);
        assertCancellationOnly(affected);
    }

    @Test
    void cancellingLastLessonDoesNotFillAnUnrelatedGap() {
        addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        assertCancellationOnly(new AffectedLesson(last, monday, LessonPriority.OPTIONAL));
    }

    @Test
    void cancellingOnlyLessonLeavesAnEmptyDay() {
        assertCancellationOnly(affected);
        assertTrue(preview(strategy.generateProposals(affected).getFirst()).isEmpty());
    }

    @Test
    void differentDurationsAtBothEndsLeaveOnlyCancellation() {
        addLesson("English", 2, 1);
        addLesson("OOP", 5, 2);
        addLesson("Bulgarian", 8, 1);
        assertCancellationOnly(affected);
    }

    @Test
    void movesLastLessonWhenFirstIsTooShort() {
        addLesson("English", 1, 1);
        Lesson last = addLesson("Bulgarian", 7, 2);
        assertOnlyMove(last);
    }

    @Test
    void absenceInSecondDestinationPeriodBlocksLastLesson() {
        Lesson first = addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        absences.save(new Absence("A1", last.getTeacher(), monday, List.of(new Period(4))));
        assertOnlyMove(first);
    }

    @Test
    void teacherConflictBlocksFirstLesson() {
        Lesson first = addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        addOtherClass(first.getTeacher(), new Room("R2", "202"));
        assertOnlyMove(last);
    }

    @Test
    void roomConflictBlocksLastLesson() {
        Lesson first = addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        addOtherClass(new Teacher("T2", "Ivan"), last.getRoom());
        assertOnlyMove(first);
    }

    @Test
    void retainedClassConflictPreventsBothMoves() {
        addLesson("English", 1, 2);
        addLesson("Bulgarian", 7, 2);
        addLesson("Overlap", 4, 1);
        assertCancellationOnly(affected);
    }

    @Test
    void approvedSubstitutionCannotBeMovedOrBypassed() {
        Lesson first = addLesson("English", 1, 2);
        addLesson("OOP", 5, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        AffectedLesson source = new AffectedLesson(last, monday, LessonPriority.OPTIONAL);
        approve("P1", ChangeItem.substitute(source, new Teacher("T2", "Ivan"), monday,
                last.getRoom(), new Period(7)));
        assertOnlyMove(first);
    }

    @Test
    void approvedMoveToAnotherDayRemovesTheLastCandidate() {
        addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        AffectedLesson source = new AffectedLesson(last, monday, LessonPriority.OPTIONAL);
        approve("P1", ChangeItem.move(source, monday.plusDays(1), last.getRoom(), new Period(7)));
        assertCancellationOnly(affected);
    }

    @Test
    void otherClassesCannotMakeCancellationInternal() {
        addLesson("English", 1, 2);
        lessons.save(new Lesson("Other", monday.getDayOfWeek(), new Teacher("T2", "Ivan"), math.getSubject(),
                new SchoolClass("C2", "11A"), math.getRoom(), List.of(new Period(7), new Period(8))));
        assertCancellationOnly(affected);
    }

    @Test
    void requiredLessonCannotBeCancelledEvenWhenBothMovesWouldFit() {
        addLesson("English", 1, 2);
        addLesson("Bulgarian", 7, 2);
        assertTrue(strategy.generateProposals(new AffectedLesson(math, monday, LessonPriority.REQUIRED)).isEmpty());
    }

    @Test
    void optionalSingleLessonCanBeReplacedByAnotherSingleLesson() {
        Lesson source = addLesson("OOP", 5, 1);
        Lesson last = addLesson("History", 6, 1);
        AffectedLesson optional = new AffectedLesson(source, monday, LessonPriority.OPTIONAL);
        List<Proposal> results = strategy.generateProposals(optional);
        assertEquals(2, results.size());
        assertEquals(List.of(ChangeItem.cancel(optional)), results.getFirst().getChanges());
        AffectedLesson moved = new AffectedLesson(last, monday, LessonPriority.REQUIRED);
        assertEquals(List.of(ChangeItem.cancel(optional), ChangeItem.move(moved, monday, last.getRoom(),
                new Period(5))), results.getLast().getChanges());
        assertDay(preview(results.getLast()), 3, 5, 0);
    }

    @Test
    void approvedIncomingMoveReservesTheLastTeachersTime() {
        Lesson first = addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        LocalDate tuesday = monday.plusDays(1);
        Lesson other = new Lesson("Other", tuesday.getDayOfWeek(), last.getTeacher(), last.getSubject(),
                new SchoolClass("C2", "11A"), last.getRoom(), List.of(new Period(1)));
        lessons.save(other);
        AffectedLesson incoming = new AffectedLesson(other, tuesday, LessonPriority.REQUIRED);
        approve("P1", ChangeItem.move(incoming, monday, new Room("R2", "202"), new Period(3)));
        assertOnlyMove(first);
    }

    @Test
    void generatingBothMovesLeavesAllRepositoriesUntouched() {
        Lesson first = addLesson("English", 1, 2);
        Lesson last = addLesson("Bulgarian", 7, 2);
        Absence absence = new Absence("A1", math.getTeacher(), monday, periods);
        absences.save(absence);
        AffectedLesson nextWeek = new AffectedLesson(math, monday.plusWeeks(1), LessonPriority.OPTIONAL);
        approve("P1", ChangeItem.cancel(nextWeek));
        Proposal existing = proposals.findById("P1");

        assertEquals(3, strategy.generateProposals(affected).size());
        assertEquals(List.of(existing), proposals.findAll());
        assertEquals(ProposalStatus.APPROVED, existing.getStatus());
        assertEquals(List.of(absence), absences.findAll());
        assertEquals(List.of(math, first, last), lessons.findAll());
        assertDay(timetable.getTimetable(monday), 1, 8, 2);
        for (ScheduledLesson lesson : timetable.getTimetable(monday)) {
            assertFalse(lesson.isChanged());
        }
    }
}
