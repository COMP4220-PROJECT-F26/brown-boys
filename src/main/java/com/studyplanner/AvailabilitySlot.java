package com.studyplanner;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

public record AvailabilitySlot(
        LocalDate date, LocalTime start, LocalTime end) {

    public AvailabilitySlot {
        if (date == null || start == null || end == null) {
            throw new IllegalArgumentException(
                    "Please enter a date, start time, and end time.");
        }

        if (start.getSecond() != 0 || start.getNano() != 0
                || end.getSecond() != 0 || end.getNano() != 0) {
            throw new IllegalArgumentException(
                    "Start and end times must use whole minutes.");
        }

        if (!end.isAfter(start)) {
            throw new IllegalArgumentException(
                    "End time must be after start time.");
        }
    }

    public int minutes() {
        return (int) Duration.between(start, end).toMinutes();
    }

    public boolean overlaps(AvailabilitySlot other) {
        return date.equals(other.date())
                && start.isBefore(other.end())
                && other.start().isBefore(end);
    }
}
