package com.studyplanner;

import org.junit.Test;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.Assert.assertEquals;

public class ExamTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T12:00:00Z"),
            ZoneOffset.UTC);

    @Test
    public void acceptsValidExam() {
        Exam exam = new Exam(
                "Calculus",
                LocalDate.of(2030, 11, 20),
                CLOCK);

        assertEquals("Calculus", exam.getName());
        assertEquals(
                LocalDate.of(2030, 11, 20),
                exam.getExamDate());
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsBlankName() {
        new Exam(
                "   ",
                LocalDate.of(2030, 11, 20),
                CLOCK);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsPastDate() {
        new Exam(
                "Calculus",
                LocalDate.of(2030, 11, 17),
                CLOCK);
    }

    @Test
    public void acceptsToday() {
        Exam exam = new Exam(
                "Calculus",
                LocalDate.of(2030, 11, 18),
                CLOCK);

        assertEquals(
                LocalDate.of(2030, 11, 18),
                exam.getExamDate());
    }
}
