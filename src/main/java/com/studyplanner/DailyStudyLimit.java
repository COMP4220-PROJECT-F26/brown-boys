package com.studyplanner;

import java.time.LocalDate;

public record DailyStudyLimit(LocalDate date, int minutes) {

    public DailyStudyLimit {
        if (date == null) {
            throw new IllegalArgumentException(
                    "Please select a date for the daily limit.");
        }

        if (minutes < 0) {
            throw new IllegalArgumentException(
                    "The daily study limit cannot be negative.");
        }
    }
}
