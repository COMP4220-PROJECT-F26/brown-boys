package com.studyplanner;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;

public final class Exam {

    private final String name;
    private final LocalDate examDate;

    public Exam(String name, LocalDate examDate, Clock clock) {
        Objects.requireNonNull(clock, "Clock must not be null.");

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Please enter an exam name.");
        }

        if (examDate == null) {
            throw new IllegalArgumentException(
                    "Please enter an exam date.");
        }

        LocalDate today = LocalDate.now(clock);

        if (examDate.isBefore(today)) {
            throw new IllegalArgumentException(
                    "The exam date cannot be in the past.");
        }

        this.name = name.strip();
        this.examDate = examDate;
    }

    public String getName() {
        return name;
    }

    public LocalDate getExamDate() {
        return examDate;
    }
}
