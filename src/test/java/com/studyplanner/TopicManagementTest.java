package com.studyplanner;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.Assert.*;

public class TopicManagementTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T12:00:00Z"),
            ZoneOffset.UTC);

    private Path databaseFile;
    private ExamRepository exams;
    private TopicRepository topics;

    @Before
    public void setUp() throws Exception {
        databaseFile = folder.getRoot().toPath().resolve("test.db");
        exams = new ExamRepository(databaseFile);
        topics = new TopicRepository(databaseFile);
    }

    private long addExam(String name) throws Exception {
        return exams.save(new Exam(
                name, LocalDate.of(2030, 11, 25), CLOCK));
    }

    @Test
    public void editPersistsAndKeepsOtherTopicUnchanged() throws Exception {
        long examId = addExam("Calculus");

        long firstId = topics.save(
                new Topic(examId, "Derivatives", 2, 90));

        topics.save(new Topic(examId, "Derivatives", 4, 60));
        var untouched = topics.findByExam(examId).get(1);

        assertTrue(topics.update(
                firstId, new Topic(examId, "Differentiation", 1, 120)));

        var saved = new TopicRepository(databaseFile).findByExam(examId);

        assertEquals(2, saved.size());
        assertEquals(firstId, saved.get(0).id());
        assertEquals(examId, saved.get(0).examId());
        assertEquals("Differentiation", saved.get(0).name());
        assertEquals(1, saved.get(0).confidence());
        assertEquals(120, saved.get(0).requiredMinutes());
        assertEquals(untouched, saved.get(1));
    }

    @Test
    public void deletePersistsAndRemovesOnlySelectedTopic() throws Exception {
        long calculus = addExam("Calculus");
        long physics = addExam("Physics");

        long firstId = topics.save(
                new Topic(calculus, "Derivatives", 2, 90));

        long remainingId = topics.save(
                new Topic(calculus, "Integrals", 3, 60));

        topics.save(new Topic(physics, "Momentum", 2, 45));
        var physicsBefore = topics.findByExam(physics);

        assertTrue(topics.delete(firstId, calculus));

        TopicRepository reopened = new TopicRepository(databaseFile);
        var remaining = reopened.findByExam(calculus);

        assertEquals(1, remaining.size());
        assertEquals(remainingId, remaining.get(0).id());
        assertEquals(physicsBefore, reopened.findByExam(physics));
    }

    @Test
    public void wrongExamCannotEditOrDeleteTopic() throws Exception {
        long calculus = addExam("Calculus");
        long physics = addExam("Physics");

        long topicId = topics.save(
                new Topic(calculus, "Derivatives", 2, 90));

        var calculusBefore = topics.findByExam(calculus);
        var physicsBefore = topics.findByExam(physics);

        assertFalse(topics.update(
                topicId, new Topic(physics, "Changed", 5, 10)));

        assertFalse(topics.delete(topicId, physics));

        assertEquals(calculusBefore, topics.findByExam(calculus));
        assertEquals(physicsBefore, topics.findByExam(physics));
    }

    @Test
    public void missingTopicDoesNotChangeSavedTopics() throws Exception {
        long examId = addExam("Calculus");
        topics.save(new Topic(examId, "Derivatives", 2, 90));

        var before = topics.findByExam(examId);

        assertFalse(topics.update(
                Long.MAX_VALUE, new Topic(examId, "Changed", 3, 60)));

        assertFalse(topics.delete(Long.MAX_VALUE, examId));
        assertEquals(before, topics.findByExam(examId));
    }
}
