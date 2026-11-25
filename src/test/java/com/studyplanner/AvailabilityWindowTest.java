package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import static org.junit.Assert.*;

public class AvailabilityWindowTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);
    private AvailabilityRepository repository;
    private Path file;

    @Before public void setUp() throws Exception {
        file = folder.newFile("windows.db").toPath();
        repository = new AvailabilityRepository(file);
    }
    private AvailabilitySlot slot(int start, int end) {
        return new AvailabilitySlot(DATE, LocalTime.of(start, 0), LocalTime.of(end, 0));
    }
    @Test public void newWindowAutomaticallyCreatesDayWithWindowLength() throws Exception {
        long id = repository.saveWindow(slot(10, 12), null);
        var reopened = new AvailabilityRepository(file);
        assertEquals(120, reopened.findLimits().get(0).minutes());
        assertEquals(id, reopened.findSlots(DATE).get(0).id());
    }
    @Test public void blankLimitKeepsExistingDailyLimitWhenAddingAnotherWindow() throws Exception {
        repository.saveWindow(slot(10, 11), 30);
        repository.saveWindow(slot(12, 14), null);
        assertEquals(30, repository.findLimits().get(0).minutes());
        assertEquals(2, repository.findSlots(DATE).size());
    }
    @Test public void overlapRollsBackChangedLimitAndLeavesOriginalWindow() throws Exception {
        repository.saveWindow(slot(10, 12), 90);
        var before = repository.findSlots(DATE);
        assertThrows(SQLException.class, () -> repository.saveWindow(slot(11, 13), 180));
        assertEquals(90, repository.findLimits().get(0).minutes());
        assertEquals(before, repository.findSlots(DATE));
    }
    @Test public void negativeLimitCreatesNeitherDayNorWindow() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> repository.saveWindow(slot(10, 11), -1));
        assertTrue(repository.findLimits().isEmpty());
        assertTrue(repository.findSlots(DATE).isEmpty());
    }
    @Test public void zeroLimitSavesWindowForADayOff() throws Exception {
        repository.saveWindow(slot(10, 11), 0);
        assertEquals(0, repository.findLimits().get(0).minutes());
        assertEquals(1, repository.findSlots(DATE).size());
    }
    @Test public void removeWindowChecksDateAndKeepsDailyLimit() throws Exception {
        long id = repository.saveWindow(slot(10, 11), 30);
        assertFalse(repository.deleteSlot(id, DATE.plusDays(1)));
        assertTrue(repository.deleteSlot(id, DATE));
        assertFalse(repository.deleteSlot(id, DATE));
        assertTrue(repository.findSlots(DATE).isEmpty());
        assertEquals(30, repository.findLimits().get(0).minutes());
    }
}
