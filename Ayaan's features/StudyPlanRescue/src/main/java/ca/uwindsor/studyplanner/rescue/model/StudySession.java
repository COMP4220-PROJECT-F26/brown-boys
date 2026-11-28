package ca.uwindsor.studyplanner.rescue.model;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/** Immutable study session; changing its status keeps the same ID and original time. */
public record StudySession(String id, String workId, LocalDateTime startsAt,
                           int minutes, SessionStatus status, boolean rescueGenerated,
                           String sourceMissedSessionId) {
    public StudySession {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(workId, "workId");
        Objects.requireNonNull(startsAt, "startsAt");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(sourceMissedSessionId, "sourceMissedSessionId");
        if (id.isBlank() || workId.isBlank() || minutes < 1 || minutes > 1440) {
            throw new IllegalArgumentException("Invalid study session.");
        }
        if (!startsAt.plusMinutes(minutes).toLocalDate().equals(startsAt.toLocalDate())) {
            throw new IllegalArgumentException("Sessions cannot cross midnight.");
        }
    }

    /** Backward-compatible constructor for sessions created before selected rescue was added. */
    public StudySession(String id, String workId, LocalDateTime startsAt, int minutes,
                        SessionStatus status, boolean rescueGenerated) {
        this(id, workId, startsAt, minutes, status, rescueGenerated, "");
    }

    public static StudySession planned(String workId, LocalDateTime start, int minutes) {
        return new StudySession(UUID.randomUUID().toString(), workId, start, minutes,
                                SessionStatus.PLANNED, false, "");
    }

    public StudySession withStatus(SessionStatus next) {
        if (status == SessionStatus.COMPLETED && next != SessionStatus.COMPLETED) {
            throw new IllegalArgumentException("Completed sessions cannot be changed.");
        }
        if (status.isMissed() && next != status) {
            throw new IllegalArgumentException("Missed session history cannot be changed.");
        }
        return new StudySession(id, workId, startsAt, minutes, next, rescueGenerated, sourceMissedSessionId);
    }

    public LocalDateTime endsAt() {
        return startsAt.plusMinutes(minutes);
    }

    public boolean overlaps(StudySession other) {
        return startsAt.isBefore(other.endsAt()) && other.startsAt.isBefore(endsAt());
    }
}
