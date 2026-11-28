package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import java.time.*;

/** Optional sample content for the demonstration button; never loaded over user data automatically. */
public final class DemoData {
    private DemoData() {}

    public static PlannerState create(LocalDate today) {
        PlannerState state = new PlannerState();
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        LocalDate exam1 = monday.plusDays(10);
        LocalDate exam2 = monday.plusDays(14);
        WorkItem circuits = WorkItem.create("ELEC 2141", "RC and RL circuits", exam1, 180, 2);
        WorkItem java = WorkItem.create("COMP 4220", "JUnit and Java basics", exam2, 150, 3);
        WorkItem math = WorkItem.create("Math", "Integration practice", exam2, 90, 1);
        state.work.add(circuits); state.work.add(java); state.work.add(math);
        LocalDate lastStudyDay = today.minusDays(1);
        if (!lastStudyDay.isBefore(monday)) {
            StudySession missed = StudySession.planned(circuits.id(), LocalDateTime.of(lastStudyDay, LocalTime.of(17, 0)), 60);
            state.sessions.add(missed.withStatus(SessionStatus.MISSED));
        } else {
            // Monday demo: no past missed session is in this week yet. Use a clearly
            // labeled simulation instead of falsely claiming a future session was missed.
            state.sessions.add(StudySession.planned(circuits.id(), LocalDateTime.of(today, LocalTime.of(17, 0)), 60)
                    .withStatus(SessionStatus.SIMULATED_MISSED));
        }
        // Preserve a completed block in the demo, while future rescue only moves unfinished time.
        LocalDate completedDay = today.minusDays(2);
        state.sessions.add(StudySession.planned(java.id(), LocalDateTime.of(completedDay, LocalTime.of(18, 0)), 30)
                .withStatus(SessionStatus.COMPLETED));
        return state;
    }
}
