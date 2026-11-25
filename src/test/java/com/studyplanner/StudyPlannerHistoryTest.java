package com.studyplanner;

import org.junit.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

public class StudyPlannerHistoryTest {

    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T10:00:00Z"), ZoneOffset.UTC);

    private final StudyPlanner planner = new StudyPlanner();

    private StudyPlanner.Task task(long topicId, int minutes) {
        return new StudyPlanner.Task(
                1, topicId, "Calculus", "Topic " + topicId,
                DATE.plusDays(3), 2, minutes);
    }

    private StudyPlanner.Session completed(int startHour, int minutes) {
        return new StudyPlanner.Session(
                task(99, minutes), DATE.atTime(startHour, 0), minutes);
    }

    private AvailabilitySlot slot(LocalDate date, int start, int end) {
        return new AvailabilitySlot(
                date, LocalTime.of(start, 0), LocalTime.of(end, 0));
    }

    @Test
    public void completedMinutesReduceDailyLimit() {
        var plan = planner.generate(
                List.of(task(1, 60)),
                List.of(slot(DATE, 11, 13)),
                List.of(new DailyStudyLimit(DATE, 90)),
                List.of(completed(9, 60)),
                CLOCK);

        assertEquals(1, plan.sessions().size());
        assertEquals(30, plan.sessions().get(0).minutes());
        assertEquals(30, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void futureCompletedSessionKeepsItsTimeReserved() {
        var plan = planner.generate(
                List.of(task(1, 120)),
                List.of(slot(DATE, 10, 13)),
                List.of(new DailyStudyLimit(DATE, 180)),
                List.of(completed(11, 60)),
                CLOCK);

        assertEquals(2, plan.sessions().size());

        assertEquals(DATE.atTime(10, 0), plan.sessions().get(0).start());
        assertEquals(DATE.atTime(11, 0), plan.sessions().get(0).end());

        assertEquals(DATE.atTime(12, 0), plan.sessions().get(1).start());
        assertEquals(DATE.atTime(13, 0), plan.sessions().get(1).end());

        assertTrue(plan.shortfalls().isEmpty());
    }

    @Test
    public void cannotReuseAnEntirelyCompletedWindow() {
        var plan = planner.generate(
                List.of(task(1, 30)),
                List.of(slot(DATE, 10, 11)),
                List.of(new DailyStudyLimit(DATE, 120)),
                List.of(completed(10, 60)),
                CLOCK);

        assertTrue(plan.sessions().isEmpty());
        assertEquals(30, plan.shortfalls().get(0).minutes());
    }

    @Test
    public void repeatedPlanningKeepsProtectedSessionsUnchanged() {
        var protectedSessions = List.of(completed(10, 60));
        var before = List.copyOf(protectedSessions);
        var tasks = List.of(task(1, 60));
        var slots = List.of(slot(DATE, 10, 13));
        var limits = List.of(new DailyStudyLimit(DATE, 180));

        var first = planner.generate(
                tasks, slots, limits, protectedSessions, CLOCK);
        var second = planner.generate(
                tasks, slots, limits, protectedSessions, CLOCK);

        assertEquals(first, second);
        assertEquals(before, protectedSessions);
        assertEquals(DATE.atTime(11, 0), first.sessions().get(0).start());
    }

    @Test
    public void lowerLimitDoesNotEraseAlreadyCompletedWork() {
        var history = List.of(completed(9, 60));

        var plan = planner.generate(
                List.of(task(1, 30)),
                List.of(slot(DATE, 10, 11)),
                List.of(new DailyStudyLimit(DATE, 30)),
                history,
                CLOCK);

        assertTrue(plan.sessions().isEmpty());
        assertEquals(30, plan.shortfalls().get(0).minutes());
        assertEquals(60, history.get(0).minutes());
    }

    @Test
    public void completedMinutesAffectOnlyTheirOwnDay() {
        var plan = planner.generate(
                List.of(task(1, 60)),
                List.of(
                        slot(DATE, 10, 11),
                        slot(DATE.plusDays(1), 10, 11)),
                List.of(
                        new DailyStudyLimit(DATE, 60),
                        new DailyStudyLimit(DATE.plusDays(1), 60)),
                List.of(completed(9, 60)),
                CLOCK);

        assertEquals(1, plan.sessions().size());
        assertEquals(DATE.plusDays(1),
                plan.sessions().get(0).start().toLocalDate());
        assertEquals(60, plan.sessions().get(0).minutes());
        assertTrue(plan.shortfalls().isEmpty());
    }
}
