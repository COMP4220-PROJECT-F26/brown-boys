package com.studyplanner;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.Assert.*;

public class AvailabilityTest {

    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);

    private AvailabilitySlot slot(int startHour, int endHour) {
        return new AvailabilitySlot(
                DATE,
                LocalTime.of(startHour, 0),
                LocalTime.of(endHour, 0));
    }

    @Test
    public void calculatesSlotDuration() {
        AvailabilitySlot slot = new AvailabilitySlot(
                DATE, LocalTime.of(14, 0), LocalTime.of(15, 30));

        assertEquals(90, slot.minutes());
    }

    @Test
    public void rejectsMissingSlotFields() {
        LocalTime start = LocalTime.of(10, 0);
        LocalTime end = LocalTime.of(11, 0);

        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(null, start, end));
        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(DATE, null, end));
        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(DATE, start, null));
    }

    @Test
    public void rejectsReversedAndEqualTimes() {
        assertThrows(IllegalArgumentException.class, () -> slot(12, 10));
        assertThrows(IllegalArgumentException.class, () -> slot(10, 10));
    }

    @Test
    public void rejectsSecondsAndFractionsOfMinute() {
        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(DATE,
                        LocalTime.of(10, 0, 1), LocalTime.of(11, 0)));

        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(DATE,
                        LocalTime.of(10, 0), LocalTime.of(11, 0, 1)));

        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(DATE,
                        LocalTime.of(10, 0, 0, 1), LocalTime.of(11, 0)));

        assertThrows(IllegalArgumentException.class,
                () -> new AvailabilitySlot(DATE,
                        LocalTime.of(10, 0), LocalTime.of(11, 0, 0, 1)));
    }

    @Test
    public void detectsPartialOverlapAndContainment() {
        AvailabilitySlot first = slot(10, 12);
        AvailabilitySlot second = slot(11, 13);

        assertTrue(first.overlaps(second));
        assertTrue(second.overlaps(first));

        AvailabilitySlot inside = new AvailabilitySlot(
                DATE, LocalTime.of(10, 30), LocalTime.of(11, 30));

        assertTrue(first.overlaps(inside));
        assertTrue(inside.overlaps(first));
    }

    @Test
    public void adjacentSlotsDoNotOverlap() {
        AvailabilitySlot first = slot(10, 11);
        AvailabilitySlot second = slot(11, 12);

        assertFalse(first.overlaps(second));
        assertFalse(second.overlaps(first));
    }

    @Test
    public void slotsOnDifferentDatesDoNotOverlap() {
        AvailabilitySlot first = slot(10, 11);
        AvailabilitySlot second = new AvailabilitySlot(
                DATE.plusDays(1), LocalTime.of(10, 0), LocalTime.of(11, 0));

        assertFalse(first.overlaps(second));
    }

    @Test
    public void allowsZeroOrPositiveDailyLimits() {
        assertEquals(0, new DailyStudyLimit(DATE, 0).minutes());
        assertEquals(120, new DailyStudyLimit(DATE, 120).minutes());
    }

    @Test
    public void rejectsNegativeDailyLimit() {
        assertThrows(IllegalArgumentException.class,
                () -> new DailyStudyLimit(DATE, -1));
    }

    @Test
    public void rejectsMissingDailyLimitDate() {
        assertThrows(IllegalArgumentException.class,
                () -> new DailyStudyLimit(null, 120));
    }
}
