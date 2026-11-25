package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

public class PlanRepositoryTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final Instant GENERATED =
            Instant.parse("2030-11-18T09:00:00Z");

    private Path file;
    private ExamRepository exams;
    private TopicRepository topics;
    private PlanRepository repository;
    private long examId;
    private long topicId;
    private StudyPlanner.Task task;

    @Before
    public void setUp() throws Exception {
        file = folder.getRoot().toPath().resolve("test.db");

        exams = new ExamRepository(file);
        topics = new TopicRepository(file);
        new AvailabilityRepository(file);
        repository = new PlanRepository(file);

        Clock clock = Clock.fixed(GENERATED, ZoneOffset.UTC);

        examId = exams.save(new Exam(
                "Calculus", LocalDate.of(2030, 11, 20), clock));

        topicId = topics.save(new Topic(examId, "Derivatives", 2, 90));

        task = new StudyPlanner.Task(
                examId, topicId, "Calculus", "Derivatives",
                LocalDate.of(2030, 11, 20), 2, 90);
    }

    private StudyPlanner.Plan samplePlan() {
        return new StudyPlanner.Plan(
                List.of(new StudyPlanner.Session(
                        task, LocalDateTime.of(2030, 11, 18, 10, 0), 60)),
                List.of(new StudyPlanner.Shortfall(task, 30)));
    }

    @Test
    public void startsWithoutGeneratedPlan() throws Exception {
        assertTrue(repository.read().isEmpty());
    }

    @Test
    public void savedPlanSurvivesReopen() throws Exception {
        var plan = samplePlan();
        repository.replace(plan, GENERATED);

        var saved = new PlanRepository(file).read().orElseThrow();

        assertEquals(GENERATED, saved.generatedAt());
        assertFalse(saved.stale());
        assertEquals(1, saved.sessions().size());
        assertTrue(saved.sessions().get(0).id() > 0);
        assertEquals(plan.sessions().get(0), saved.sessions().get(0).session());
        assertEquals(PlanRepository.Status.PLANNED,
                saved.sessions().get(0).status());
        assertEquals(plan.shortfalls(), saved.shortfalls());
    }

    @Test
    public void rebuildingReplacesInsteadOfAddingDuplicates() throws Exception {
        repository.replace(samplePlan(), GENERATED);
        repository.replace(samplePlan(), GENERATED.plusSeconds(60));

        var saved = repository.read().orElseThrow();

        assertEquals(1, saved.sessions().size());
        assertEquals(1, saved.shortfalls().size());
        assertEquals(GENERATED.plusSeconds(60), saved.generatedAt());
    }

    @Test
    public void failedSaveKeepsPreviousPlan() throws Exception {
        repository.replace(samplePlan(), GENERATED);
        var before = repository.read().orElseThrow();

        var invalid = new StudyPlanner.Plan(
                samplePlan().sessions(),
                List.of(new StudyPlanner.Shortfall(task, -1)));

        assertThrows(SQLException.class,
                () -> repository.replace(invalid, GENERATED.plusSeconds(60)));

        assertEquals(before, repository.read().orElseThrow());
    }

    @Test
    public void inputChangesMarkPlanOutOfDate() throws Exception {
        repository.replace(samplePlan(), GENERATED);

        assertTrue(topics.update(
                topicId, new Topic(examId, "Updated topic", 2, 90)));

        assertTrue(repository.read().orElseThrow().stale());
    }

    @Test
    public void deletingExamRemovesUnfinishedPlanRows() throws Exception {
        repository.replace(samplePlan(), GENERATED);
        assertTrue(exams.delete(examId));

        var saved = repository.read().orElseThrow();

        assertTrue(saved.sessions().isEmpty());
        assertTrue(saved.shortfalls().isEmpty());
        assertTrue(saved.stale());
    }

    @Test
    public void completedHistorySurvivesRebuildAndExamDeletion() throws Exception {
        repository.replace(samplePlan(), GENERATED);
        var original = repository.read().orElseThrow().sessions().get(0);

        // Set up a completed session as a test fixture.
        try (Connection connection = Database.open(
                "jdbc:sqlite:" + file.toAbsolutePath());
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE study_plan_sessions
                     SET status = 'COMPLETED' WHERE id = ?
                     """)) {
            statement.setLong(1, original.id());
            statement.executeUpdate();
        }

        repository.replace(new StudyPlanner.Plan(
                List.of(),
                List.of(new StudyPlanner.Shortfall(task, 30))),
                GENERATED.plusSeconds(60));

        assertTrue(exams.delete(examId));

        var saved = repository.read().orElseThrow();

        assertEquals(1, saved.sessions().size());
        assertEquals(original.id(), saved.sessions().get(0).id());
        assertEquals(original.session(), saved.sessions().get(0).session());
        assertEquals(PlanRepository.Status.COMPLETED,
                saved.sessions().get(0).status());
    }
}
