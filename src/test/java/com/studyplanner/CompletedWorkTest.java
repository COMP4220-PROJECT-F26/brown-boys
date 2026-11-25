package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

public class CompletedWorkTest {

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private Path database;
    private TopicRepository topics;
    private PlanRepository plans;
    private long examId;
    private long topicId;
    private long sessionId;

    @Before
    public void setUp() throws Exception {
        database = temporary.newFile("completion.db").toPath();

        var exams = new ExamRepository(database);
        topics = new TopicRepository(database);
        new AvailabilityRepository(database);
        plans = new PlanRepository(database);

        var clock = Clock.fixed(
                Instant.parse("2030-11-18T09:00:00Z"),
                ZoneOffset.UTC);
        var date = LocalDate.of(2030, 11, 18);

        examId = exams.save(new Exam(
                "Calculus", date.plusDays(1), clock));
        topicId = topics.save(new Topic(
                examId, "Derivatives", 1, 120));

        var task = new StudyPlanner.Task(
                examId, topicId, "Calculus", "Derivatives",
                date.plusDays(1), 1, 120);

        var session = new StudyPlanner.Session(
                task, date.atTime(LocalTime.of(10, 0)), 60);

        plans.replace(
                new StudyPlanner.Plan(
                        List.of(session), List.of()),
                clock.instant());

        sessionId = plans.read().orElseThrow()
                .sessions().get(0).id();
    }

    @Test
    public void completionSurvivesReloadAndCountsOnce()
            throws Exception {

        assertTrue(plans.markCompleted(sessionId));
        assertFalse(plans.markCompleted(sessionId));

        var reloaded = new PlanRepository(database)
                .read().orElseThrow();

        assertEquals(1, reloaded.sessions().size());

        var saved = reloaded.sessions().get(0);
        assertEquals(sessionId, saved.id());
        assertEquals(PlanRepository.Status.COMPLETED, saved.status());
        assertEquals(60, saved.session().minutes());
    }

    @Test
    public void missingSessionChangesNothing() throws Exception {
        assertFalse(plans.markCompleted(Long.MAX_VALUE));

        var saved = plans.read().orElseThrow()
                .sessions().get(0);

        assertEquals(PlanRepository.Status.PLANNED, saved.status());
    }

    @Test
    public void outdatedPlanCannotBeCompleted() throws Exception {
        assertTrue(topics.update(
                topicId,
                new Topic(examId, "Derivatives", 2, 120)));

        assertTrue(plans.read().orElseThrow().stale());
        assertFalse(plans.markCompleted(sessionId));

        var saved = plans.read().orElseThrow()
                .sessions().get(0);

        assertEquals(PlanRepository.Status.PLANNED, saved.status());
    }

    @Test
    public void estimateCannotBeBelowCompletedMinutes()
            throws Exception {

        assertTrue(plans.markCompleted(sessionId));

        assertThrows(SQLException.class, () ->
                topics.update(
                        topicId,
                        new Topic(examId, "Derivatives", 1, 59)));

        assertEquals(
                120,
                topics.findByExam(examId).get(0).requiredMinutes());

        assertTrue(topics.update(
                topicId,
                new Topic(examId, "Derivatives", 1, 60)));

        assertEquals(
                60,
                topics.findByExam(examId).get(0).requiredMinutes());
    }
}
