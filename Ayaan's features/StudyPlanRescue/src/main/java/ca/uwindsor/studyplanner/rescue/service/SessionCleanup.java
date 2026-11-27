package ca.uwindsor.studyplanner.rescue.service;

import ca.uwindsor.studyplanner.rescue.model.SessionStatus;
import ca.uwindsor.studyplanner.rescue.model.StudySession;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/** Non-mutating cleanup preview. The UI obtains confirmation and backs up before applying. */
public final class SessionCleanup {
    private SessionCleanup() {}

    public enum Scope {
        SIMULATED("Simulated misses + their unfinished replacements"),
        PAST_PLANNED("Past unfinished planned sessions"),
        VISIBLE("Only currently visible (filtered) sessions"),
        ALL("ALL sessions (keeps study goals and availability)");
        private final String label;
        Scope(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    /** Returns a stable set of IDs; never mutates the input. */
    public static Set<String> preview(List<StudySession> sessions, Scope scope,
                                      Set<String> visibleIds, LocalDateTime now) {
        Objects.requireNonNull(sessions);
        Objects.requireNonNull(scope);
        Objects.requireNonNull(now);
        Set<String> result = new LinkedHashSet<>();
        switch (scope) {
            case SIMULATED -> {
                Set<String> simulatedIds = sessions.stream()
                        .filter(s -> s.status() == SessionStatus.SIMULATED_MISSED)
                        .map(StudySession::id).collect(Collectors.toSet());
                for (StudySession s : sessions) {
                    if (simulatedIds.contains(s.id()) ||
                            (s.status() == SessionStatus.PLANNED && s.rescueGenerated()
                            && simulatedIds.contains(s.sourceMissedSessionId()))) {
                        result.add(s.id());
                    }
                }
            }
            case PAST_PLANNED -> {
                for (StudySession s : sessions) {
                    if (s.status() == SessionStatus.PLANNED && !s.endsAt().isAfter(now)) result.add(s.id());
                }
            }
            case VISIBLE -> {
                if (visibleIds == null) throw new IllegalArgumentException("Visible session IDs required.");
                for (StudySession s : sessions) if (visibleIds.contains(s.id())) result.add(s.id());
            }
            case ALL -> { for (StudySession s : sessions) result.add(s.id()); }
        }
        return Collections.unmodifiableSet(result);
    }

    /** A new list that leaves the source collection untouched until save succeeds. */
    public static List<StudySession> afterRemoval(List<StudySession> sessions, Set<String> ids) {
        Objects.requireNonNull(sessions);
        Objects.requireNonNull(ids);
        return sessions.stream().filter(s -> !ids.contains(s.id())).toList();
    }
}
