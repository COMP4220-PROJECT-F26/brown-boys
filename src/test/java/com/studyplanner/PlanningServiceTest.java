package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

import static org.junit.Assert.*;

public class PlanningServiceTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T09:00:00Z"), ZoneOffset.UTC);

    private ExamRepository exams;
    private TopicRepository topics;
    private AvailabilityRepository availability;
    private PlanRepository plans;
    private PlanningService service;

    @Before
    public void setUp() throws Exception {
        var file = folder.getRoot().toPath().resolve("test.db");
        exams = new ExamRepository(file);
        topics = new TopicRepository(file);
        availability = new AvailabilityRepository(file);
        plans = new PlanRepository(file);
        service = new PlanningService(
                exams, topics, availability, plans, CLOCK);
    }

    @Test
    public void generatesAndUpdatesPlanFromSavedData() throws Exception {
        long examId = exams.save(new Exam(
                "Calculus", DATE.plusDays(2), CLOCK));

        topics.save(new Topic(examId, "Derivatives", 1, 90));
        topics.save(new Topic(examId, "Integrals", 3, 90));

        availability.saveLimit(new DailyStudyLimit(DATE, 120));
        availability.addSlot(new AvailabilitySlot(
                DATE, LocalTime.of(10, 0), LocalTime.of(13, 0)));

        var first = service.generate();

        assertEquals(2, first.sessions().size());
        assertEquals("Derivatives",
                first.sessions().get(0).session().task().topicName());
        assertEquals(90, first.sessions().get(0).session().minutes());
        assertEquals(30, first.sessions().get(1).session().minutes());
        assertEquals(60, first.shortfalls().get(0).minutes());
        assertFalse(first.stale());
        assertEquals(first, plans.read().orElseThrow());

        availability.saveLimit(new DailyStudyLimit(DATE, 60));
        assertTrue(plans.read().orElseThrow().stale());

        var updated = service.generate();

        assertEquals(1, updated.sessions().size());
        assertEquals(60, updated.sessions().get(0).session().minutes());
        assertEquals(120, updated.shortfalls().stream()
                .mapToInt(StudyPlanner.Shortfall::minutes).sum());
        assertFalse(updated.stale());
    }

    @Test
    public void requiresAtLeastOneTopic() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> service.generate());
        assertTrue(plans.read().isEmpty());
    }
}
