package ca.uwindsor.studyplanner.group.model;
import java.time.LocalDate;
import java.time.LocalTime;
public record TimeOption(LocalDate date, LocalTime start, LocalTime end, int memberCount) {
    @Override public String toString() { return date + " " + start + "–" + end; }
}
