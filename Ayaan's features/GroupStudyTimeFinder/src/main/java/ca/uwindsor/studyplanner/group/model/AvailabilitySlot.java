package ca.uwindsor.studyplanner.group.model;
import java.time.DayOfWeek;
import java.time.LocalTime;
public record AvailabilitySlot(String id, String memberId, DayOfWeek day,
                               LocalTime start, LocalTime end) {
    public AvailabilitySlot {
        if (id == null || id.isBlank() || memberId == null || memberId.isBlank() ||
            day == null || start == null || end == null || !start.isBefore(end))
            throw new IllegalArgumentException("Availability end time must be after its start time.");
    }
}
