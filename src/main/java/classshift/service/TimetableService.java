package classshift.service;

import classshift.model.*;
import classshift.repository.LessonRepository;
import classshift.repository.ProposalRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TimetableService {
    public static class ConflictingApprovalsException extends IllegalStateException {
        private ConflictingApprovalsException(String key) {
            super("Multiple approved changes for " + key);
        }
    }

    private final LessonRepository lessons;
    private final ProposalRepository proposals;

    public TimetableService(LessonRepository lessons, ProposalRepository proposals) {
        this.lessons = lessons;
        this.proposals = proposals;
    }

    public List<ScheduledLesson> getTimetable(LocalDate date) {
        List<ScheduledLesson> result = new ArrayList<>();
        List<Lesson> weekly = lessons.findByDayOfWeek(date.getDayOfWeek());
        Map<String, ChangeItem> changes = new HashMap<>();

        for (Proposal proposal : proposals.findByStatus(ProposalStatus.APPROVED)) {
            for (ChangeItem change : proposal.getChanges()) {
                // A move keeps its original identity even when it lands on another Monday.
                String key = change.getLesson().getId() + ":" + change.getOriginalDate();
                ChangeItem previous = changes.put(key, change);
                boolean leaves = date.equals(change.getOriginalDate());
                boolean arrives = date.equals(change.getProposedDate());
                if (previous != null && (leaves || arrives || date.equals(previous.getProposedDate()))) {
                    ConflictingApprovalsException conflict = new ConflictingApprovalsException(key);
                    System.getLogger(TimetableService.class.getName()).log(System.Logger.Level.WARNING,
                            conflict.getMessage());
                    throw conflict;
                }
                if (leaves) {
                    weekly.remove(change.getLesson());
                }
                if (arrives) {
                    result.add(new ScheduledLesson(change));
                }
            }
        }
        for (Lesson lesson : weekly) {
            result.add(new ScheduledLesson(lesson, date));
        }
        Collections.sort(result);
        return result;
    }

    /** ChangeItem can target only the original weekly occurrence, never an earlier change. */
    public boolean isUnchanged(AffectedLesson affected) {
        return isUnchanged(affected, getTimetable(affected.getOriginalDate()));
    }

    boolean isUnchanged(AffectedLesson affected, List<ScheduledLesson> day) {
        Lesson original = affected.getLesson();
        for (ScheduledLesson scheduled : day) {
            if (scheduled.matches(affected)) {
                Lesson current = scheduled.getLesson();
                return !scheduled.isChanged()
                        && current.getTeacher().equals(original.getTeacher())
                        && current.getSubject().equals(original.getSubject())
                        && current.getRoom().equals(original.getRoom())
                        && current.getSchoolClass().equals(original.getSchoolClass())
                        && current.getPeriods().equals(original.getPeriods());
            }
        }
        return false;
    }
}
