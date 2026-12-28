package classshift.strategy;

import classshift.model.*;
import classshift.repository.memory.InMemoryAbsenceRepository;
import classshift.repository.memory.InMemoryLessonRepository;
import classshift.repository.memory.InMemoryProposalRepository;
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
    private final ProposalValidator validator = new ProposalValidator(timetable, absences);
    private final ZoneId zone = ZoneId.of("Europe/Sofia");
    private final Clock clock = Clock.fixed(monday.atStartOfDay(zone).toInstant(), zone);
    private final SchedulingStrategy strategy = new CancellationStrategy(validator, clock);

    @BeforeEach
    void setUp() {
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
}
