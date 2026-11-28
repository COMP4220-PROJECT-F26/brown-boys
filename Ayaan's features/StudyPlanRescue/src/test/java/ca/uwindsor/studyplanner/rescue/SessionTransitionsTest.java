package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.SessionTransitions;
import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;

public class SessionTransitionsTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 26, 17, 0);
    private static final StudySession PLANNED = StudySession.planned("goal-1", START, 60);

    @Test(expected = IllegalArgumentException.class)
    public void cannotMarkFutureSessionMissed() {
        SessionTransitions.markMissed(PLANNED, START.minusDays(1));
    }

    @Test(expected = IllegalArgumentException.class)
    public void cannotMarkSessionMissedWhileStillInProgress() {
        SessionTransitions.markMissed(PLANNED, START.plusMinutes(45));
    }

    @Test public void canMarkMissedOnceSessionHasEnded() {
        StudySession missed = SessionTransitions.markMissed(PLANNED, START.plusMinutes(60));
        assertEquals(SessionStatus.MISSED, missed.status());
        assertEquals(PLANNED.id(), missed.id());
        assertEquals(PLANNED.startsAt(), missed.startsAt());
    }

    @Test public void demoSimulationIsDistinctFromRealMissedHistory() {
        StudySession simulated = SessionTransitions.simulateMissed(PLANNED);
        assertEquals(SessionStatus.SIMULATED_MISSED, simulated.status());
        assertTrue(simulated.status().isMissed());
        assertEquals(PLANNED.id(), simulated.id());
        assertEquals(PLANNED.startsAt(), simulated.startsAt());
    }

    @Test(expected = IllegalArgumentException.class)
    public void completedSessionCannotBeSimulatedAsMissed() {
        SessionTransitions.simulateMissed(PLANNED.withStatus(SessionStatus.COMPLETED));
    }

    @Test(expected = IllegalArgumentException.class)
    public void simulatedMissedHistoryCannotBeMarkedCompleted() {
        SessionTransitions.simulateMissed(PLANNED).withStatus(SessionStatus.COMPLETED);
    }
}
