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
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProposalRankingServiceIntegrationTest {
    private final LocalDate monday = LocalDate.of(2027, 1, 11);
    private final LocalDate tuesday = monday.plusDays(1);
    private final ZoneId zone = ZoneId.of("Europe/Sofia");
    private final Clock clock = Clock.fixed(monday.atStartOfDay(zone).toInstant(), zone);
    private final SchoolClass group = new SchoolClass("C1", "11V");
    private final InMemoryLessonRepository lessons = new InMemoryLessonRepository();
    private final InMemoryTeacherRepository teachers = new InMemoryTeacherRepository();
    private final InMemoryProposalRepository proposals = new InMemoryProposalRepository();
    private final InMemoryAbsenceRepository absences = new InMemoryAbsenceRepository();
    private final TimetableService timetable = new TimetableService(lessons, proposals);
    private final InMemoryTeacherAvailabilityRepository workingHours = new InMemoryTeacherAvailabilityRepository();
    private final AvailabilityService availability = new AvailabilityService(timetable, absences, workingHours);
    private final ProposalValidator validator = new ProposalValidator(timetable, availability);
    private final TimetableMetricsService metrics = new TimetableMetricsService(timetable, validator);
    private final ProposalScoringService scoring = new ProposalScoringService(metrics, validator);
    private final ProposalRankingService ranking = new ProposalRankingService(scoring);
    private final ProposalGenerator generator = new ProposalGenerator(List.of(
            new SubstitutionStrategy(teachers, timetable, availability, clock),
            new SwapStrategy(timetable, validator, clock),
            new CancellationStrategy(timetable, validator, clock)), validator, clock);
    private Lesson math;

    private Lesson add(String id, SchoolClass schoolClass, LocalDate date, List<Period> periods) {
        Lesson lesson = new Lesson(id, date.getDayOfWeek(), new Teacher("T" + id, id), new Subject("S" + id, id),
                schoolClass, new Room("R" + id, id), periods);
        WorkingWeek.configure(workingHours, lesson.getTeacher());
        lessons.save(lesson);
        teachers.save(lesson.getTeacher());
        return lesson;
    }

    @BeforeEach
    void setUp() {
        add("English", group, monday, List.of(new Period(1), new Period(2)));
        math = add("Math", group, monday, List.of(new Period(3), new Period(4)));
        add("History", group, monday, List.of(new Period(5), new Period(6)));
        add("Biology", group, tuesday, List.of(new Period(1), new Period(2)));
        absences.save(new Absence("A1", math.getTeacher(), monday, math.getPeriods()));
    }

    private List<Proposal> generate(LessonPriority priority) {
        return generator.generateProposals(new AffectedLesson(math, monday, priority));
    }

    private void assertScores(List<ScoredProposal> ranked, int... scores) {
        assertEquals(scores.length, ranked.size());
        for (int i = 0; i < scores.length; i++) {
            assertEquals(scores[i], ranked.get(i).getScore().getTotalPenalty());
            assertEquals(ProposalStatus.PENDING, ranked.get(i).getProposal().getStatus());
        }
    }

    @Test
    void optionalCompactionsBeatSubstitutionsSwapsAndCancellationOnly() {
        List<ScoredProposal> ranked = ranking.rank(generate(LessonPriority.OPTIONAL));
        assertScores(ranked, 4, 4, 10, 10, 10, 10, 10, 30, 65);
        for (int i = 0; i < 2; i++) {
            List<ChangeItem> changes = ranked.get(i).getProposal().getChanges();
            assertEquals(2, ranked.get(i).getCancelledPeriodCount());
            assertEquals(ChangeType.CANCEL, changes.getFirst().getType());
            assertEquals(ChangeType.MOVE, changes.getLast().getType());
            assertEquals(math.getPeriods(), changes.getLast().getProposedPeriods());
        }
        assertEquals(ChangeType.SUBSTITUTE, ranked.get(2).getProposal().getChanges().getFirst().getType());
        assertEquals(ChangeType.MOVE, ranked.get(5).getProposal().getChanges().getFirst().getType());
        assertEquals(tuesday, ranked.get(7).getProposal().getChanges().getFirst().getProposedDate());
        assertEquals(1, ranked.getLast().getProposal().getChanges().size());
        assertEquals(2, ranked.getLast().getCancelledPeriodCount());
    }

    @Test
    void preferredPreservationComesBeforeAllCancellations() {
        List<ScoredProposal> ranked = ranking.rank(generate(LessonPriority.PREFERRED));
        assertScores(ranked, 10, 10, 10, 10, 10, 30, 104, 104, 165);
        for (int i = 0; i < ranked.size(); i++) {
            assertEquals(i < 6 ? 0 : 2, ranked.get(i).getCancelledPeriodCount());
        }
    }

    @Test
    void requiredLessonHasNoCancellationAlternatives() {
        List<ScoredProposal> ranked = ranking.rank(generate(LessonPriority.REQUIRED));
        assertScores(ranked, 10, 10, 10, 10, 10, 30);
        for (ScoredProposal result : ranked) {
            assertEquals(0, result.getCancelledPeriodCount());
        }
    }

    @Test
    void fewerCancelledPeriodsTakePrecedenceOverFewerChanges() {
        List<Proposal> options = generate(LessonPriority.OPTIONAL);
        Proposal doubleCancellation = null;
        Proposal crossDateSwap = null;
        for (Proposal option : options) {
            ChangeItem change = option.getChanges().getFirst();
            if (change.getType() == ChangeType.CANCEL && option.getChanges().size() == 1) {
                doubleCancellation = option;
            }
            if (tuesday.equals(change.getProposedDate())) {
                crossDateSwap = option;
            }
        }
        assertNotNull(doubleCancellation);
        assertNotNull(crossDateSwap);
        SchoolClass other = new SchoolClass("C2", "11A");
        add("Art", other, monday, List.of(new Period(1)));
        Lesson single = add("Music", other, monday, List.of(new Period(2)));
        add("Sport", other, monday, List.of(new Period(3)));
        // A one-period gap costs 35 including the change. The cross-date swap adds 30.
        List<ChangeItem> changes = new ArrayList<>(crossDateSwap.getChanges());
        changes.add(ChangeItem.cancel(new AffectedLesson(single, monday, LessonPriority.OPTIONAL)));
        Proposal combined = new Proposal("Combined", monday, changes);
        List<ScoredProposal> ranked = ranking.rank(List.of(doubleCancellation, combined));
        assertScores(ranked, 65, 65);
        assertSame(combined, ranked.getFirst().getProposal());
        assertEquals(1, ranked.getFirst().getCancelledPeriodCount());
        assertEquals(2, ranked.getLast().getCancelledPeriodCount());
    }

    @Test
    void fewerChangesWinAndCompleteTiesKeepInputOrderInEitherDirection() {
        List<Proposal> options = generate(LessonPriority.REQUIRED);
        List<Proposal> covers = new ArrayList<>();
        List<Proposal> swaps = new ArrayList<>();
        for (Proposal option : options) {
            ChangeItem first = option.getChanges().getFirst();
            if (first.getType() == ChangeType.SUBSTITUTE) {
                covers.add(option);
            } else if (monday.equals(first.getProposedDate())) {
                swaps.add(option);
            }
        }
        for (List<Proposal> order : List.of(covers, covers.reversed())) {
            List<Proposal> input = new ArrayList<>(swaps);
            input.addAll(order);
            List<ScoredProposal> ranked = ranking.rank(input);
            assertScores(ranked, 10, 10, 10, 10, 10);
            for (int i = 0; i < order.size(); i++) {
                assertSame(order.get(i), ranked.get(i).getProposal());
            }
            assertSame(swaps.getFirst(), ranked.get(3).getProposal());
            assertSame(swaps.getLast(), ranked.get(4).getProposal());
        }
    }

    @Test
    void emptyAndAllInvalidInputsReturnEmptyLists() {
        assertTrue(ranking.rank(List.of()).isEmpty());
        List<Proposal> options = generate(LessonPriority.REQUIRED);
        Proposal rejected = options.getFirst();
        rejected.reject();
        Proposal approved = options.getLast();
        approved.approve();
        assertTrue(ranking.rank(List.of(rejected, approved)).isEmpty());
        assertEquals(ProposalStatus.REJECTED, rejected.getStatus());
        assertEquals(ProposalStatus.APPROVED, approved.getStatus());
    }

    @Test
    void newAbsenceExcludesOnlyInvalidCandidates() {
        List<Proposal> options = generate(LessonPriority.OPTIONAL);
        Proposal cover = options.getFirst();
        Teacher teacher = cover.getChanges().getFirst().getProposedTeacher();
        absences.save(new Absence("A2", teacher, monday, math.getPeriods()));
        List<ScoredProposal> ranked = ranking.rank(options);
        assertFalse(ranked.isEmpty());
        assertTrue(ranked.size() < options.size());
        int validCount = 0;
        for (Proposal option : options) {
            if (validator.validate(option).isValid()) {
                validCount++;
            }
            assertEquals(ProposalStatus.PENDING, option.getStatus());
        }
        assertEquals(validCount, ranked.size());
        for (ScoredProposal result : ranked) {
            assertNotSame(cover, result.getProposal());
            assertTrue(validator.validate(result.getProposal()).isValid());
        }
    }

    @Test
    void rankingPreservesInputRepositoriesAndTimetable() {
        List<Proposal> input = generate(LessonPriority.OPTIONAL);
        List<Proposal> original = List.copyOf(input);
        List<Lesson> weekly = lessons.findAll();
        List<Teacher> staff = teachers.findAll();
        List<Absence> registered = absences.findAll();
        proposals.save(input.getFirst());

        List<ScoredProposal> ranked = ranking.rank(input);
        assertEquals(original.size(), ranked.size());
        assertEquals(original, input);
        for (Proposal proposal : input) {
            assertEquals(ProposalStatus.PENDING, proposal.getStatus());
        }
        assertEquals(List.of(original.getFirst()), proposals.findAll());
        assertEquals(weekly, lessons.findAll());
        assertEquals(staff, teachers.findAll());
        assertEquals(registered, absences.findAll());
        for (Lesson lesson : weekly) {
            LocalDate date = lesson.getDayOfWeek() == monday.getDayOfWeek() ? monday : tuesday;
            assertTrue(timetable.isUnchanged(new AffectedLesson(lesson, date, LessonPriority.REQUIRED)));
        }
    }
}
