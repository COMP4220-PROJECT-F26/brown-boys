package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.SessionFilters;
import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.Assert.*;

public class SessionFiltersTest {
    private final LocalDateTime now = LocalDateTime.of(2026, 11, 26, 12, 0);
    private final WorkItem circuits = WorkItem.create("ELEC 2141", "RC Circuits", LocalDate.of(2026, 12, 3), 120, 2);
    private final WorkItem math = WorkItem.create("Math", "Integration", LocalDate.of(2026, 12, 8), 90, 2);
    private final StudySession planned = StudySession.planned(circuits.id(), now.plusDays(1), 30);
    private final StudySession completed = new StudySession("done", math.id(), now.minusDays(2), 30,
            SessionStatus.COMPLETED, false);
    private final StudySession simulated = new StudySession("simulated", circuits.id(), now.plusDays(2), 60,
            SessionStatus.SIMULATED_MISSED, false);
    private final StudySession missed = new StudySession("missed", circuits.id(), now.minusDays(1), 30,
            SessionStatus.MISSED, false);

    private boolean matches(StudySession session, WorkItem goal, String id, SessionFilters.Status status,
                            SessionFilters.DateRange date, String text) {
        return SessionFilters.matches(session, goal, id, status, date, text, now);
    }

    @Test public void allFilterShowsEverything() {
        assertTrue(matches(planned, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, ""));
        assertTrue(matches(completed, math, "", SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, ""));
    }
    @Test public void courseFilterMatchesIdNotJustCourseLabel() {
        assertTrue(matches(planned, circuits, circuits.id(), SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, ""));
        assertFalse(matches(completed, math, circuits.id(), SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, ""));
    }
    @Test public void statusPlannedAndCompletedAreDistinct() {
        assertTrue(matches(planned, circuits, "", SessionFilters.Status.PLANNED, SessionFilters.DateRange.ALL, ""));
        assertFalse(matches(completed, math, "", SessionFilters.Status.PLANNED, SessionFilters.DateRange.ALL, ""));
        assertTrue(matches(completed, math, "", SessionFilters.Status.COMPLETED, SessionFilters.DateRange.ALL, ""));
    }
    @Test public void missedCombinesSimulatedAndRealButSpecificModesSeparateThem() {
        assertTrue(matches(simulated, circuits, "", SessionFilters.Status.MISSED, SessionFilters.DateRange.ALL, ""));
        assertTrue(matches(missed, circuits, "", SessionFilters.Status.MISSED, SessionFilters.DateRange.ALL, ""));
        assertTrue(matches(simulated, circuits, "", SessionFilters.Status.SIMULATED, SessionFilters.DateRange.ALL, ""));
        assertFalse(matches(missed, circuits, "", SessionFilters.Status.SIMULATED, SessionFilters.DateRange.ALL, ""));
        assertTrue(matches(missed, circuits, "", SessionFilters.Status.REAL_MISSED, SessionFilters.DateRange.ALL, ""));
    }
    @Test public void upcomingOnlyShowsFuturePlannedNotFutureSimulatedMisses() {
        assertTrue(matches(planned, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.UPCOMING, ""));
        assertFalse(matches(simulated, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.UPCOMING, ""));
        assertFalse(matches(completed, math, "", SessionFilters.Status.ALL, SessionFilters.DateRange.UPCOMING, ""));
    }
    @Test public void pastShowsEndedHistory() {
        assertTrue(matches(completed, math, "", SessionFilters.Status.ALL, SessionFilters.DateRange.PAST, ""));
        assertFalse(matches(planned, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.PAST, ""));
    }
    @Test public void searchMatchesCourseOrTopicCaseInsensitively() {
        assertTrue(matches(planned, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, "rc"));
        assertTrue(matches(planned, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, "ElEC"));
        assertFalse(matches(planned, circuits, "", SessionFilters.Status.ALL, SessionFilters.DateRange.ALL, "physics"));
    }
    @Test public void combiningFiltersCannotModifySessions() {
        var before = planned;
        assertFalse(matches(planned, circuits, math.id(), SessionFilters.Status.PLANNED, SessionFilters.DateRange.UPCOMING, "RC"));
        assertEquals(before, planned);
    }
}
