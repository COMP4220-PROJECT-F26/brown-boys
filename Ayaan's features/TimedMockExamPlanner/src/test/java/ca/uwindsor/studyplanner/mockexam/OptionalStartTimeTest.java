package ca.uwindsor.studyplanner.mockexam;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.service.MockExamService;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;
import java.nio.file.*;
import java.time.*;
import java.util.Base64;
import org.junit.Test;
import static org.junit.Assert.*;

public class OptionalStartTimeTest {
    @Test public void optionalTimeSurvivesSaveReloadAndMidnightRemainsDistinct() throws Exception {
        Path file = Files.createTempDirectory("time-optional").resolve("planner-data.tsv");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam withoutTime = s.addExam("ELEC 2141", "Practice", LocalDate.of(2026,12,4).atStartOfDay(), 5, 10, 70, false);
        MockExam actualMidnight = s.addExam("Math", "Midnight", LocalDate.of(2026,12,4).atStartOfDay(), 5, 10, 70, true);
        MockExamService reloaded = new MockExamService(new LocalStorage(file));
        assertFalse(reloaded.getExam(withoutTime.id()).hasScheduledTime());
        assertTrue(reloaded.getExam(actualMidnight.id()).hasScheduledTime());
        assertEquals(withoutTime, reloaded.getExam(withoutTime.id()));
    }
    @Test public void oldEightFieldExamRecordsAreReadAsSpecifiedTimes() throws Exception {
        Path file = Files.createTempDirectory("time-legacy").resolve("planner-data.tsv");
        String course = Base64.getUrlEncoder().withoutPadding().encodeToString("ELEC 2141".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String title = Base64.getUrlEncoder().withoutPadding().encodeToString("Practice".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Files.writeString(file, "TIMED_MOCK_EXAMS\t1\nEXAM\told-id\t" + course + "\t" + title + "\t2026-12-04T17:00:09.854866600\t5\t10\t70\n");
        MockExamService s = new MockExamService(new LocalStorage(file));
        MockExam old = s.getExam("old-id");
        assertTrue(old.hasScheduledTime());
        assertEquals(17, old.scheduledFor().getHour());
        assertEquals(9, old.scheduledFor().getSecond());
        s.updateExam(new MockExam(old.id(), old.course(), old.title(), old.scheduledFor(),
                old.durationMinutes(), old.questionCount(), old.targetPercent(), old.hasScheduledTime()));
        assertTrue(new MockExamService(new LocalStorage(file)).getExam("old-id").hasScheduledTime());
    }
}
