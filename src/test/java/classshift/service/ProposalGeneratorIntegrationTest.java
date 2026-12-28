package classshift.service;

import classshift.WorkingWeek;
import classshift.model.*;
import classshift.repository.memory.*;
import classshift.strategy.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProposalGeneratorIntegrationTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final ZoneId zone = ZoneId.of("Europe/Sofia");
    private final Clock clock = Clock.fixed(monday.atStartOfDay(zone).toInstant(), zone);
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final Teacher substitute = new Teacher("T1", "Elena");
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryTeacherRepository teachers = new InMemoryTeacherRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);
    private final SchedulingStrategy substitution = new SubstitutionStrategy(teachers, timetable, availability, clock);
    private final SchedulingStrategy swap = new SwapStrategy(timetable, validator, clock);
    private final SchedulingStrategy cancellation = new CancellationStrategy(timetable, validator, clock);
    private final List<SchedulingStrategy> strategies = List.of(substitution, swap, cancellation);
    private final ProposalGenerator generator = new ProposalGenerator(strategies, validator, clock);

    private final Lesson math = lesson("Math", monday, 3);
    private final Lesson first = lesson("English", monday, 1);
    private final Lesson last = lesson("History", monday, 7);
    private final Lesson next = lesson("Biology", tuesday, 5);
    private final AffectedLesson affected = new AffectedLesson(math, monday, LessonPriority.PREFERRED);

    private Lesson lesson(String name, LocalDate date, int start) {
        return new Lesson(name, date.getDayOfWeek(), new Teacher("T" + name, name),
                new Subject("S" + name, name), group, new Room("R" + name, name),
                List.of(new Period(start), new Period(start + 1)));
    }

    @BeforeEach
    void setUp() {
        WorkingWeek.configure(workingHours, substitute, math.getTeacher(), first.getTeacher(), last.getTeacher(),
                next.getTeacher());
        lessons.save(math);
        teachers.save(math.getTeacher());
        teachers.save(substitute);
        absences.save(new Absence("A1", math.getTeacher(), monday, math.getPeriods()));
    }

    private void addPartners() {
        for (Lesson partner : List.of(first, last, next)) {
            lessons.save(partner);
            teachers.save(partner.getTeacher());
        }
    }

    private ChangeItem moveToMath(Lesson partner, LocalDate date) {
        AffectedLesson source = new AffectedLesson(partner, date, LessonPriority.REQUIRED);
        return ChangeItem.move(source, monday, partner.getRoom(), new Period(3));
    }

    private void assertContainsOnce(List<Proposal> results, ChangeItem... changes) {
        int count = 0;
        for (Proposal proposal : results) {
            if (proposal.getChanges().size() == changes.length && proposal.getChanges().containsAll(List.of(changes))) {
                count++;
            }
        }
        assertEquals(1, count, List.of(changes).toString());
    }

    @Test
    void combinesSubstitutionsSameDayAndCrossDateSwapsAndBothCompactions() {
        addPartners();
        List<Proposal> results = generator.generateProposals(affected);
        assertEquals(10, results.size());
        for (Teacher teacher : List.of(substitute, first.getTeacher(), last.getTeacher(), next.getTeacher())) {
            assertContainsOnce(results, ChangeItem.substitute(affected, teacher, monday, math.getRoom(), new Period(3)));
        }
        assertContainsOnce(results, ChangeItem.move(affected, monday, math.getRoom(), new Period(1)),
                moveToMath(first, monday));
        assertContainsOnce(results, ChangeItem.move(affected, monday, math.getRoom(), new Period(7)),
                moveToMath(last, monday));
        assertContainsOnce(results, ChangeItem.move(affected, tuesday, math.getRoom(), new Period(5)),
                moveToMath(next, tuesday));
        assertContainsOnce(results, ChangeItem.cancel(affected));
        assertContainsOnce(results, ChangeItem.cancel(affected), moveToMath(first, monday));
        assertContainsOnce(results, ChangeItem.cancel(affected), moveToMath(last, monday));
    }

    @Test
    void everyAlternativeIsPendingValidAndPreservesDurationAndRequestedPriority() {
        addPartners();
        for (LessonPriority priority : LessonPriority.values()) {
            AffectedLesson source = new AffectedLesson(math, monday, priority);
            List<Proposal> results = generator.generateProposals(source);
            assertEquals(priority == LessonPriority.REQUIRED ? 7 : 10, results.size());
            if (priority != LessonPriority.REQUIRED) {
                assertContainsOnce(results, ChangeItem.cancel(source));
                assertContainsOnce(results, ChangeItem.cancel(source), moveToMath(first, monday));
                assertContainsOnce(results, ChangeItem.cancel(source), moveToMath(last, monday));
            }
            for (Proposal proposal : results) {
                assertEquals(ProposalStatus.PENDING, proposal.getStatus());
                assertEquals(monday, proposal.getDate());
                assertTrue(validator.validate(proposal).isValid());
                int targets = 0;
                for (ChangeItem change : proposal.getChanges()) {
                    if (change.getLesson().equals(math) && change.getOriginalDate().equals(monday)) {
                        targets++;
                        assertEquals(priority, change.getPriority());
                    }
                    if (change.getType() == ChangeType.CANCEL) {
                        assertNotEquals(LessonPriority.REQUIRED, priority);
                    } else {
                        assertEquals(change.getLesson().getPeriods().size(), change.getProposedPeriods().size());
                    }
                }
                assertEquals(1, targets);
            }
        }
    }

    @Test
    void repeatedStrategiesWithFreshIdentifiersReturnEachSolutionOnlyOnce() {
        addPartners();
        ProposalGenerator repeated = new ProposalGenerator(
                List.of(substitution, swap, cancellation, cancellation, swap, substitution), validator, clock);
        List<Proposal> expected = generator.generateProposals(affected);
        List<Proposal> actual = repeated.generateProposals(affected);
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            assertNotEquals(expected.get(i).getId(), actual.get(i).getId());
            assertEquals(expected.get(i).getChanges(), actual.get(i).getChanges());
        }
    }

    @Test
    void oppositeDirectionsOfTheSameSwapAreOneAlternative() {
        lessons.save(first);
        AffectedLesson source = new AffectedLesson(math, monday, LessonPriority.REQUIRED);
        AffectedLesson partner = new AffectedLesson(first, monday, LessonPriority.REQUIRED);
        Proposal forward = swap.generateProposals(source).getFirst();
        Proposal reverse = swap.generateProposals(partner).getFirst();
        assertEquals(forward.getChanges().reversed(), reverse.getChanges());
        assertEquals(List.of(forward), generator.validAlternatives(source, List.of(forward, reverse), monday));
    }

    @Test
    void rejectsNonPendingWrongPriorityAndUnrelatedProposals() {
        lessons.save(first);
        Proposal rejected = substitution.generateProposals(affected).getFirst();
        rejected.reject();
        Proposal approved = cancellation.generateProposals(affected).getFirst();
        approved.approve();
        Proposal unrelated = cancellation.generateProposals(
                new AffectedLesson(first, monday, LessonPriority.OPTIONAL)).getFirst();
        Proposal wrongPriority = cancellation.generateProposals(
                new AffectedLesson(math, monday, LessonPriority.OPTIONAL)).getFirst();
        assertTrue(generator.validAlternatives(affected,
                List.of(rejected, approved, unrelated, wrongPriority), monday).isEmpty());
    }

    @Test
    void finalValidationExcludesSubstitutionAfterNewAbsenceAndSwapAfterRoomConflict() {
        lessons.save(first);
        Proposal cover = substitution.generateProposals(affected).getFirst();
        Proposal exchange = swap.generateProposals(affected).getFirst();
        Proposal cancel = cancellation.generateProposals(affected).getFirst();
        absences.save(new Absence("A2", substitute, monday, List.of(new Period(4))));
        lessons.save(new Lesson("Blocker", monday.getDayOfWeek(), new Teacher("TB", "Ivan"),
                math.getSubject(), new SchoolClass("C2", "11A"), math.getRoom(), first.getPeriods()));
        assertEquals(List.of(cancel), generator.validAlternatives(affected, List.of(cover, exchange, cancel), monday));
        List<Proposal> results = generator.generateProposals(affected);
        assertEquals(1, results.size());
        assertContainsOnce(results, ChangeItem.cancel(affected));
    }

    @Test
    void alreadyCancelledOccurrenceHasNoSolutions() {
        addPartners();
        Proposal approved = cancellation.generateProposals(affected).getFirst();
        approved.approve();
        proposals.save(approved);
        assertTrue(generator.generateProposals(affected).isEmpty());
    }

    @Test
    void noAvailableTeacherOrPartnerForRequiredLesson() {
        absences.save(new Absence("A2", substitute, monday, math.getPeriods()));
        assertTrue(generator.generateProposals(new AffectedLesson(math, monday, LessonPriority.REQUIRED)).isEmpty());
    }

    @Test
    void allStrategiesRejectPastDatesAndBothWeekendDays() {
        for (LocalDate date : List.of(monday.minusWeeks(1), monday.plusDays(5), monday.plusDays(6))) {
            Lesson source = lesson("Source", date, 3);
            lessons.save(source);
            lessons.save(lesson("Partner", date, 5));
            AffectedLesson request = new AffectedLesson(source, date, LessonPriority.OPTIONAL);
            for (SchedulingStrategy strategy : strategies) {
                assertTrue(strategy.generateProposals(request).isEmpty());
            }
            assertTrue(generator.generateProposals(request).isEmpty());
        }
    }

    @Test
    void generationPreservesStoredDataAndRecurringTimetable() {
        addPartners();
        Proposal stored = cancellation.generateProposals(
                new AffectedLesson(math, monday.plusWeeks(1), LessonPriority.OPTIONAL)).getFirst();
        stored.approve();
        proposals.save(stored);
        List<Teacher> beforeTeachers = teachers.findAll();
        List<Absence> beforeAbsences = absences.findAll();
        List<Lesson> beforeLessons = lessons.findAll();

        assertEquals(10, generator.generateProposals(affected).size());
        assertEquals(beforeTeachers, teachers.findAll());
        assertEquals(beforeAbsences, absences.findAll());
        assertEquals(beforeLessons, lessons.findAll());
        assertEquals(List.of(stored), proposals.findAll());
        assertEquals(ProposalStatus.APPROVED, stored.getStatus());
        for (Lesson lesson : beforeLessons) {
            assertSame(lesson, lessons.findById(lesson.getId()));
            LocalDate date = lesson.equals(next) ? tuesday : monday;
            assertTrue(timetable.isUnchanged(new AffectedLesson(lesson, date, LessonPriority.PREFERRED)));
        }
    }
}
