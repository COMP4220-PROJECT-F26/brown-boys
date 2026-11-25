package com.studyplanner;

import org.junit.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

public class StudyPlannerTest {

    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T09:00:00Z"), ZoneOffset.UTC);

    private final StudyPlanner planner = new StudyPlanner();

    private StudyPlanner.Task task(
            long examId, long topicId, int daysUntilExam,
            int confidence, int minutes) {

        return new StudyPlanner.Task(
                examId, topicId,
                "Exam " + examId, "Topic " + topicId,
                DATE.plusDays(daysUntilExam), confidence, minutes);
    }

    private AvailabilitySlot slot(LocalDate date, int start, int end) {
        return new AvailabilitySlot(
                date, LocalTime.of(start, 0), LocalTime.of(end, 0));
    }

    @Test
    public void showsMinutesThatCannotFit() {
        var plan = planner.generate(
                List.of(task(1, 1, 1, 2, 360)),
                List.of(slot(DATE, 10, 14)),
                List.of(new DailyStudyLimit(DATE, 240)),
                CLOCK);

        assertEquals(240, plan.sessions().get(0).minutes());
        assertEquals(120, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void examsShareTimeAndDailyLimit() {
        var plan = planner.generate(
                List.of(
                        task(1, 1, 1, 2, 90),
                        task(2, 2, 2, 2, 90)),
                List.of(slot(DATE, 10, 13)),
                List.of(new DailyStudyLimit(DATE, 120)),
                CLOCK);

        assertEquals(2, plan.sessions().size());
        assertEquals(90, plan.sessions().get(0).minutes());
        assertEquals(30, plan.sessions().get(1).minutes());

        assertEquals(
                plan.sessions().get(0).end(),
                plan.sessions().get(1).start());

        assertEquals(60, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void doesNotScheduleOnOrAfterExamDay() {
        var plan = planner.generate(
                List.of(task(1, 1, 0, 2, 60)),
                List.of(
                        slot(DATE, 10, 11),
                        slot(DATE.plusDays(1), 10, 11)),
                List.of(
                        new DailyStudyLimit(DATE, 60),
                        new DailyStudyLimit(DATE.plusDays(1), 60)),
                CLOCK);

        assertTrue(plan.sessions().isEmpty());
        assertEquals(60, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void earlierExamWinsBeforeConfidence() {
        var plan = planner.generate(
                List.of(
                        task(1, 1, 2, 1, 60),
                        task(2, 2, 1, 5, 60)),
                List.of(slot(DATE, 10, 11)),
                List.of(new DailyStudyLimit(DATE, 60)),
                CLOCK);

        assertEquals(2L, plan.sessions().get(0).task().examId());
        assertEquals(1L, plan.shortfalls().get(0).task().examId());
    }

    @Test
    public void weakerTopicsComeFirstThenTopicId() {
        var plan = planner.generate(
                List.of(
                        task(1, 3, 1, 2, 30),
                        task(1, 2, 1, 1, 30),
                        task(1, 1, 1, 1, 30)),
                List.of(slot(DATE, 10, 12)),
                List.of(new DailyStudyLimit(DATE, 90)),
                CLOCK);

        var ids = plan.sessions().stream()
                .map(session -> session.task().topicId())
                .toList();

        assertEquals(List.of(1L, 2L, 3L), ids);
        assertTrue(plan.shortfalls().isEmpty());
    }

    @Test
    public void ignoresPastTimeAndStartsAtNextWholeMinute() {
        Clock currentClock = Clock.fixed(
                Instant.parse("2030-11-18T10:00:30Z"), ZoneOffset.UTC);

        var plan = planner.generate(
                List.of(task(1, 1, 1, 2, 60)),
                List.of(
                        slot(DATE.minusDays(1), 10, 11),
                        slot(DATE, 9, 10),
                        slot(DATE, 10, 11)),
                List.of(new DailyStudyLimit(DATE, 60)),
                currentClock);

        assertEquals(1, plan.sessions().size());
        assertEquals(
                LocalDateTime.of(DATE, LocalTime.of(10, 1)),
                plan.sessions().get(0).start());

        assertEquals(59, plan.sessions().get(0).minutes());
        assertEquals(1, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void zeroDailyLimitCreatesNoSessions() {
        var plan = planner.generate(
                List.of(task(1, 1, 1, 2, 60)),
                List.of(slot(DATE, 10, 11)),
                List.of(new DailyStudyLimit(DATE, 0)),
                CLOCK);

        assertTrue(plan.sessions().isEmpty());
        assertEquals(60, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void repeatedGenerationProducesSamePlan() {
        var tasks = List.of(task(1, 1, 1, 2, 90));
        var slots = List.of(slot(DATE, 10, 12));
        var limits = List.of(new DailyStudyLimit(DATE, 120));

        var first = planner.generate(tasks, slots, limits, CLOCK);
        var second = planner.generate(tasks, slots, limits, CLOCK);

        assertEquals(first, second);
    }

    @Test
    public void usesEarliestSlotsAndSeparateLimitsForEachDay() {
        var plan = planner.generate(
                List.of(task(1, 1, 2, 2, 150)),
                List.of(
                        slot(DATE.plusDays(1), 10, 12),
                        slot(DATE, 10, 11)),
                List.of(
                        new DailyStudyLimit(DATE, 45),
                        new DailyStudyLimit(DATE.plusDays(1), 120)),
                CLOCK);

        assertEquals(2, plan.sessions().size());

        assertEquals(DATE,
                plan.sessions().get(0).start().toLocalDate());
        assertEquals(45, plan.sessions().get(0).minutes());

        assertEquals(DATE.plusDays(1),
                plan.sessions().get(1).start().toLocalDate());
        assertEquals(105, plan.sessions().get(1).minutes());

        assertTrue(plan.shortfalls().isEmpty());
    }
}
