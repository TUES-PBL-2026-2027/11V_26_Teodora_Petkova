package classshift;

import classshift.model.*;
import classshift.repository.jdbc.IsolatedPostgresSchema;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

public class Main {
    public static void main(String[] args) throws IOException, SQLException {
        if (args.length == 1 && "--postgres".equals(args[0])) {
            try (IsolatedPostgresSchema database = new IsolatedPostgresSchema()) {
                database.initialize();
                database.loadDemo();
                demonstrate(database, Clock.systemDefaultZone());
            }
            return;
        }
        System.out.println("ClassShift is running.");
    }

    private static void demonstrate(IsolatedPostgresSchema database, Clock clock) {
        JdbcApplication app = new JdbcApplication(database, clock);
        System.out.println("Weekly lessons in PostgreSQL: " + app.getLessons().findAll().size());
        LocalDate monday = LocalDate.now(clock).with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        Lesson math = app.getLessons().findById("DEMO_11A_1_MATH");
        Absence absence = new Absence("DEMO_ABSENCE", math.getTeacher(), monday, math.getPeriods());
        app.getAbsences().save(absence);
        ScheduledLesson source = app.getAffectedLessons().findAffectedLessons(absence).getFirst();
        AffectedLesson affected = app.getAffectedLessons().assignPriority(source, LessonPriority.OPTIONAL);
        System.out.printf("%s absent on %s, periods %s. Affected lesson: %s (OPTIONAL)%n",
                absence.getTeacher().getName(), monday, periods(absence.getPeriods()), source.getLesson().getId());

        List<Proposal> options = app.getGenerator().generateProposals(affected);
        List<ScoredProposal> ranked = app.getRanking().rank(options);
        printRanking(ranked);
        if (ranked.isEmpty()) {
            return;
        }

        Proposal best = ranked.getFirst().getProposal();
        app.getApproval().savePending(best);
        app.getApproval().approve(best.getId());

        JdbcApplication reader = new JdbcApplication(database, clock);
        printResult(reader, best.getId(), math.getSchoolClass(), monday);
    }

    private static void printRanking(List<ScoredProposal> ranked) {
        System.out.printf("%d valid proposals, lowest penalty first:%n", ranked.size());
        for (ScoredProposal option : ranked) {
            System.out.printf("%3d points", option.getScore().getTotalPenalty());
            for (ChangeItem change : option.getProposal().getChanges()) {
                System.out.printf(" | %s %s", change.getType(), change.getLesson().getSubject().getName());
                if (change.getType() != ChangeType.CANCEL) {
                    System.out.printf(" → %s %s (%s)", change.getProposedDate(),
                            periods(change.getProposedPeriods()), change.getProposedTeacher().getName());
                }
            }
            System.out.println();
        }
    }

    private static void printResult(JdbcApplication reader, String id, SchoolClass schoolClass, LocalDate monday) {
        Proposal decision = reader.getProposals().findById(id);
        System.out.printf("First proposal: %s. Timetable for %s on %s:%n",
                decision.getStatus(), schoolClass.getName(), monday);
        for (ScheduledLesson lesson : reader.getTimetable().getTimetable(monday)) {
            if (lesson.getLesson().getSchoolClass().equals(schoolClass)) {
                System.out.printf("  %s %s (%s)%n", periods(lesson.getPeriods()),
                        lesson.getLesson().getSubject().getName(), lesson.getTeacher().getName());
            }
        }
        List<Notification> notices = reader.getNotifications().findByProposal(decision);
        System.out.printf("%d pending notifications. New on retry: %d%n", notices.size(),
                reader.getNotificationService().generatePending(decision.getId()).size());
        if (!notices.isEmpty()) {
            System.out.println(reader.getNotificationService().buildMessage(notices.getFirst()));
        }
    }

    private static String periods(List<Period> periods) {
        return periods.getFirst().getNumber() + "–" + periods.getLast().getNumber();
    }
}
