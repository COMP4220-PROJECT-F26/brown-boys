package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.Assert.*;

public class AvailabilityRepositoryTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);

    private Path file;
    private AvailabilityRepository repository;

    @Before
    public void setUp() throws Exception {
        file = folder.getRoot().toPath().resolve("test.db");
        repository = new AvailabilityRepository(file);
    }

    private AvailabilitySlot slot(int startHour, int endHour) {
        return new AvailabilitySlot(
                DATE,
                LocalTime.of(startHour, 0),
                LocalTime.of(endHour, 0));
    }

    @Test
    public void savesDayAndSlotAfterReopen() throws Exception {
        DailyStudyLimit limit = new DailyStudyLimit(DATE, 120);
        repository.saveLimit(limit);

        AvailabilitySlot original = new AvailabilitySlot(
                DATE, LocalTime.of(14, 15), LocalTime.of(15, 45));

        long id = repository.addSlot(original);
        AvailabilityRepository reopened = new AvailabilityRepository(file);

        assertEquals(List.of(limit), reopened.findLimits());

        var saved = reopened.findSlots(DATE);
        assertEquals(1, saved.size());
        assertTrue(id > 0);
        assertEquals(id, saved.get(0).id());
        assertEquals(original, saved.get(0).slot());
        assertEquals(90, saved.get(0).slot().minutes());
    }

    @Test
    public void changingLimitKeepsSlotsAndSupportsZero() throws Exception {
        repository.saveLimit(new DailyStudyLimit(DATE, 120));
        repository.addSlot(slot(10, 11));

        var before = repository.findSlots(DATE);

        repository.saveLimit(new DailyStudyLimit(DATE, 0));

        AvailabilityRepository reopened = new AvailabilityRepository(file);

        assertEquals(
                List.of(new DailyStudyLimit(DATE, 0)),
                reopened.findLimits());
        assertEquals(before, reopened.findSlots(DATE));
    }

    @Test
    public void rejectsOverlapsWithoutChangingSavedSlots() throws Exception {
        repository.saveLimit(new DailyStudyLimit(DATE, 180));
        repository.addSlot(slot(10, 12));

        var before = repository.findSlots(DATE);

        AvailabilitySlot[] conflicting = {
                slot(11, 13),
                slot(9, 11),
                slot(10, 12),
                slot(9, 13),
                new AvailabilitySlot(
                        DATE, LocalTime.of(10, 30), LocalTime.of(11, 30))
        };

        for (AvailabilitySlot candidate : conflicting) {
            SQLException error = assertThrows(
                    SQLException.class,
                    () -> repository.addSlot(candidate));

            assertTrue(error.getMessage().contains("overlap"));
            assertEquals(before, repository.findSlots(DATE));
        }
    }

    @Test
    public void allowsAdjacentSlotsAndOrdersByTime() throws Exception {
        repository.saveLimit(new DailyStudyLimit(DATE, 120));

        repository.addSlot(slot(11, 12));
        repository.addSlot(slot(10, 11));

        var saved = repository.findSlots(DATE);

        assertEquals(2, saved.size());
        assertEquals(slot(10, 11), saved.get(0).slot());
        assertEquals(slot(11, 12), saved.get(1).slot());
    }

    @Test
    public void sameTimesOnDifferentDaysAreAllowed() throws Exception {
        LocalDate tomorrow = DATE.plusDays(1);

        repository.saveLimit(new DailyStudyLimit(DATE, 60));
        repository.saveLimit(new DailyStudyLimit(tomorrow, 60));

        repository.addSlot(slot(10, 11));
        repository.addSlot(new AvailabilitySlot(
                tomorrow, LocalTime.of(10, 0), LocalTime.of(11, 0)));

        assertEquals(1, repository.findSlots(DATE).size());
        assertEquals(1, repository.findSlots(tomorrow).size());
    }

    @Test
    public void slotNeedsSavedDay() throws Exception {
        assertThrows(SQLException.class,
                () -> repository.addSlot(slot(10, 11)));

        assertTrue(repository.findSlots(DATE).isEmpty());
    }

    @Test
    public void zeroLimitDayCanHaveNoSlots() throws Exception {
        repository.saveLimit(new DailyStudyLimit(DATE, 0));

        assertEquals(
                List.of(new DailyStudyLimit(DATE, 0)),
                repository.findLimits());
        assertTrue(repository.findSlots(DATE).isEmpty());
    }
}
