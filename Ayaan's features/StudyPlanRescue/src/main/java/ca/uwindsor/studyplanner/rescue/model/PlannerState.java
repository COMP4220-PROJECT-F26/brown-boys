package ca.uwindsor.studyplanner.rescue.model;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.*;

/** State used by the UI and the on-disk save file. */
public final class PlannerState {
    public final List<WorkItem> work = new ArrayList<>();
    public final List<StudySession> sessions = new ArrayList<>();
    public final EnumMap<DayOfWeek, Availability> availability = new EnumMap<>(DayOfWeek.class);
    public int chunkMinutes = 30;

    public PlannerState() {
        for (DayOfWeek day : DayOfWeek.values()) {
            boolean weekend = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
            availability.put(day, new Availability(day, weekend ? LocalTime.of(10, 0) : LocalTime.of(17, 0),
                    weekend ? LocalTime.of(13, 0) : LocalTime.of(20, 0), true));
        }
    }

    public WorkItem findWork(String id) {
        return work.stream().filter(w -> w.id().equals(id)).findFirst().orElse(null);
    }

    public int completedMinutes(String workId) {
        return sessions.stream().filter(s -> s.workId().equals(workId)
                && s.status() == SessionStatus.COMPLETED).mapToInt(StudySession::minutes).sum();
    }

    public int futurePlannedMinutes(String workId, java.time.LocalDateTime now) {
        return sessions.stream().filter(s -> s.workId().equals(workId)
                && s.status() == SessionStatus.PLANNED && s.endsAt().isAfter(now))
                .mapToInt(StudySession::minutes).sum();
    }
}
