package ca.uwindsor.studyplanner.rescue.service;

import ca.uwindsor.studyplanner.rescue.model.SessionStatus;
import ca.uwindsor.studyplanner.rescue.model.StudySession;
import ca.uwindsor.studyplanner.rescue.model.WorkItem;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

/** Pure, non-destructive session filtering used by the Swing table. */
public final class SessionFilters {
    private SessionFilters() {}

    public enum Status {
        ALL("All statuses"), PLANNED("Planned"), COMPLETED("Completed"),
        MISSED("Missed (both types)"), SIMULATED("Simulated missed"),
        REAL_MISSED("Real missed");
        public final String label;
        Status(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum DateRange {
        ALL("All dates"), UPCOMING("Upcoming planned"), PAST("Past sessions");
        public final String label;
        DateRange(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    /** Empty courseId means any course; search checks course and topic, case-insensitively. */
    public static boolean matches(StudySession session, WorkItem goal, String courseId,
                                  Status status, DateRange dateRange, String search,
                                  LocalDateTime now) {
        Objects.requireNonNull(session);
        Objects.requireNonNull(status);
        Objects.requireNonNull(dateRange);
        Objects.requireNonNull(now);
        if (courseId != null && !courseId.isBlank() && !session.workId().equals(courseId)) return false;
        if (status != Status.ALL) {
            boolean valid = switch (status) {
                case PLANNED -> session.status() == SessionStatus.PLANNED;
                case COMPLETED -> session.status() == SessionStatus.COMPLETED;
                case MISSED -> session.status().isMissed();
                case SIMULATED -> session.status() == SessionStatus.SIMULATED_MISSED;
                case REAL_MISSED -> session.status() == SessionStatus.MISSED;
                default -> true;
            };
            if (!valid) return false;
        }
        if (dateRange == DateRange.UPCOMING &&
                !(session.status() == SessionStatus.PLANNED && session.startsAt().isAfter(now))) return false;
        if (dateRange == DateRange.PAST && session.endsAt().isAfter(now)) return false;
        String query = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (!query.isEmpty()) {
            if (goal == null) return false;
            String haystack = (goal.course() + " " + goal.topic()).toLowerCase(Locale.ROOT);
            return haystack.contains(query);
        }
        return true;
    }
}
