package ca.uwindsor.studyplanner.rescue.model;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;

/** One weekly recurring daily study window. */
public record Availability(DayOfWeek day, LocalTime start, LocalTime end, boolean enabled) {
    public Availability {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("Availability end must be after its start.");
        }
    }
}
