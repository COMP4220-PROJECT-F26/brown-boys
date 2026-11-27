package ca.uwindsor.studyplanner.rescue.service;

import ca.uwindsor.studyplanner.rescue.model.SessionStatus;
import ca.uwindsor.studyplanner.rescue.model.StudySession;
import java.time.LocalDateTime;
import java.util.Objects;

/** Validates real missed sessions separately from clearly labeled demo simulations. */
public final class SessionTransitions {
    private SessionTransitions() {}

    /** Only an already-ended planned session can become a real missed session. */
    public static StudySession markMissed(StudySession session, LocalDateTime now) {
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(now, "now");
        requirePlanned(session);
        if (session.endsAt().isAfter(now)) {
            throw new IllegalArgumentException("This session has not ended yet. "
                    + "Use 'Simulate missed (demo)' to test a future session.");
        }
        return session.withStatus(SessionStatus.MISSED);
    }

    /** Explicit demonstration only; saved distinctly from a real missed session. */
    public static StudySession simulateMissed(StudySession session) {
        Objects.requireNonNull(session, "session");
        requirePlanned(session);
        return session.withStatus(SessionStatus.SIMULATED_MISSED);
    }

    private static void requirePlanned(StudySession session) {
        if (session.status() != SessionStatus.PLANNED) {
            throw new IllegalArgumentException("Only a planned session can be marked missed.");
        }
    }
}
