package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.Assert.*;

public class CompletionPlanningTest {

    private static final LocalDate DATE = LocalDate.of(2030, 11, 18);
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T09:00:00Z"), ZoneOffset.UTC);

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private Path database;
    private ExamRepository exams;
    private TopicRepository topics;
    private AvailabilityRepository availability;
    private PlanRepository plans;
    private PlanningService service;
    private long examId;
    private long topicId;

    @Before
    public void setUp() throws Exception {
        database = temporary.newFile("planning.db").toPath();

        exams = new ExamRepository(database);
        topics = new TopicRepository(database);
        availability = new AvailabilityRepository(database);
        plans = new PlanRepository(database);

        service = new PlanningService(
                exams, topics, availability, plans, CLOCK);

        examId = exams.save(new Exam(
                "Calculus", DATE.plusDays(2), CLOCK));

        topicId = topics.save(new Topic(
                examId, "Derivatives", 1, 120));

        availability.saveLimit(new DailyStudyLimit(DATE, 120));

        availability.addSlot(new AvailabilitySlot(
                DATE, LocalTime.of(10, 0), LocalTime.of(11, 0)));

        availability.addSlot(new AvailabilitySlot(
                DATE, LocalTime.of(12, 0), LocalTime.of(13, 0)));

        service.generate();
    }

    private List<PlanRepository.SavedSession> planned(
            PlanRepository.SavedPlan plan) {

        return plan.sessions().stream()
                .filter(s -> s.status() == PlanRepository.Status.PLANNED)
                .toList();
    }

    private List<PlanRepository.SavedSession> completed(
            PlanRepository.SavedPlan plan) {

        return plan.sessions().stream()
                .filter(s -> s.status() == PlanRepository.Status.COMPLETED)
                .toList();
    }

    @Test
    public void regenerationSchedulesOnlyRemainingWork() throws Exception {
        var first = planned(plans.read().orElseThrow()).get(0);

        service.complete(first.id());
        var rebuilt = service.generate();

        assertEquals(List.of(first.id()),
                completed(rebuilt).stream()
                        .map(PlanRepository.SavedSession::id).toList());

        assertEquals(1, planned(rebuilt).size());

        var remaining = planned(rebuilt).get(0).session();
        assertEquals(60, remaining.minutes());
        assertEquals(DATE.atTime(12, 0), remaining.start());
        assertTrue(rebuilt.shortfalls().isEmpty());
    }

    @Test
    public void completedMinutesStillUseTheDailyLimit() throws Exception {
        var first = planned(plans.read().orElseThrow()).get(0);
        service.complete(first.id());

        availability.saveLimit(new DailyStudyLimit(DATE, 60));
        var rebuilt = service.generate();

        assertEquals(1, completed(rebuilt).size());
        assertTrue(planned(rebuilt).isEmpty());
        assertEquals(1, rebuilt.shortfalls().size());
        assertEquals(60, rebuilt.shortfalls().get(0).minutes());
    }

    @Test
    public void duplicateCompletionIsSafeAndStaleRequestsAreRejected()
            throws Exception {

        var original = planned(plans.read().orElseThrow());
        long firstId = original.get(0).id();
        long secondId = original.get(1).id();

        service.complete(firstId);
        service.complete(firstId);

        topics.update(topicId,
                new Topic(examId, "Derivatives", 2, 120));

        assertEquals(1, completed(service.complete(firstId)).size());

        assertThrows(IllegalArgumentException.class,
                () -> service.complete(secondId));

        assertThrows(IllegalArgumentException.class,
                () -> service.complete(Long.MAX_VALUE));

        assertEquals(1, completed(plans.read().orElseThrow()).size());
    }

    @Test
    public void restartAndRenamePreserveTheCompletedSnapshot()
            throws Exception {

        var first = planned(plans.read().orElseThrow()).get(0);
        service.complete(first.id());

        topics.update(topicId,
                new Topic(examId, "Integrals", 1, 120));

        var restarted = new PlanningService(
                new ExamRepository(database),
                new TopicRepository(database),
                new AvailabilityRepository(database),
                new PlanRepository(database),
                CLOCK);

        var rebuilt = restarted.generate();

        var history = completed(rebuilt).get(0);
        assertEquals(first.id(), history.id());
        assertEquals("Derivatives",
                history.session().task().topicName());

        assertEquals("Integrals",
                planned(rebuilt).get(0).session().task().topicName());

        assertEquals(60, planned(rebuilt).get(0).session().minutes());
    }

    @Test
    public void deletingExamKeepsCompletedHistory() throws Exception {
        var first = planned(plans.read().orElseThrow()).get(0);
        service.complete(first.id());

        assertTrue(exams.delete(examId));

        var rebuilt = service.generate();

        assertEquals(1, rebuilt.sessions().size());
        assertEquals(first.id(), completed(rebuilt).get(0).id());
        assertEquals("Calculus",
                completed(rebuilt).get(0).session().task().examName());

        assertTrue(planned(rebuilt).isEmpty());
        assertTrue(rebuilt.shortfalls().isEmpty());
    }
}
