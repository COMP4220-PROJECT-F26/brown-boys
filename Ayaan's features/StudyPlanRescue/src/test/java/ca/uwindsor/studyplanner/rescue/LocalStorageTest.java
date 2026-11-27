package ca.uwindsor.studyplanner.rescue;

import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.storage.LocalStorage;
import org.junit.Test;
import java.nio.file.*;
import java.time.*;
import static org.junit.Assert.*;

public class LocalStorageTest {
    @Test public void roundTripPreservesSessionsAndUnicode() throws Exception {
        Path file = Files.createTempFile("rescue-test", ".tsv");
        try {
            PlannerState before = new PlannerState();
            before.chunkMinutes = 45;
            WorkItem item = WorkItem.create("Français / ELEC", "Énergie & circuits", LocalDate.of(2026, 12, 1), 90, 2);
            before.work.add(item);
            before.sessions.add(StudySession.planned(item.id(), LocalDateTime.of(2026, 11, 27, 10, 0), 30)
                    .withStatus(SessionStatus.MISSED));
            before.sessions.add(StudySession.planned(item.id(), LocalDateTime.of(2026, 11, 28, 10, 0), 30)
                    .withStatus(SessionStatus.SIMULATED_MISSED));
            before.availability.put(DayOfWeek.MONDAY, new Availability(DayOfWeek.MONDAY,
                    LocalTime.of(8, 0), LocalTime.of(10, 30), false));
            LocalStorage.save(file, before);
            PlannerState after = LocalStorage.load(file);
            assertEquals(before.work, after.work);
            assertEquals(before.sessions, after.sessions);
            assertEquals(before.availability, after.availability);
            assertEquals(45, after.chunkMinutes);
        } finally { Files.deleteIfExists(file); }
    }
}
