package ca.uwindsor.studyplanner.rescue.service;

import ca.uwindsor.studyplanner.rescue.model.StudySession;
import java.util.List;
import java.util.Map;

/** Result of a rescue; remainingMinutes contains goals not placed in this week's slots. */
public record RescueResult(List<StudySession> sessions, Map<String, Integer> remainingMinutes,
                           int scheduledMinutes, int discardedPlannedSessions) {
    public int totalRemainingMinutes() {
        return remainingMinutes.values().stream().mapToInt(Integer::intValue).sum();
    }
}
