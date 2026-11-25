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
import java.time.ZoneOffset;

import static org.junit.Assert.*;

public class TopicRepositoryTest {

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
    public void newExamHasNoTopics() throws Exception {
        long examId = addExam("Calculus");

        assertTrue(topics.findByExam(examId).isEmpty());
    }

    @Test
    public void savesAndReloadsAllTopicDetails() throws Exception {
        long examId = addExam("Calculus");

        long topicId = topics.save(
                new Topic(examId, "Derivatives", 2, 90));

        var saved = new TopicRepository(databaseFile).findByExam(examId);

        assertEquals(1, saved.size());
        assertTrue(topicId > 0);
        assertEquals(topicId, saved.get(0).id());
        assertEquals(examId, saved.get(0).examId());
        assertEquals("Derivatives", saved.get(0).name());
        assertEquals(2, saved.get(0).confidence());
        assertEquals(90, saved.get(0).requiredMinutes());
    }

    @Test
    public void keepsEachExamsTopicsSeparate() throws Exception {
        long calculus = addExam("Calculus");
        long physics = addExam("Physics");

        topics.save(new Topic(calculus, "Derivatives", 2, 90));
        topics.save(new Topic(physics, "Momentum", 3, 60));

        var calculusTopics = topics.findByExam(calculus);
        var physicsTopics = topics.findByExam(physics);

        assertEquals(1, calculusTopics.size());
        assertEquals("Derivatives", calculusTopics.get(0).name());

        assertEquals(1, physicsTopics.size());
        assertEquals("Momentum", physicsTopics.get(0).name());
    }

    @Test
    public void rejectsTopicForMissingExam() throws Exception {
        assertThrows(SQLException.class,
                () -> topics.save(
                        new Topic(99999, "Derivatives", 2, 90)));

        assertTrue(topics.findByExam(99999).isEmpty());
    }

    @Test
    public void deletingExamRemovesOnlyItsTopics() throws Exception {
        long calculus = addExam("Calculus");
        long physics = addExam("Physics");

        topics.save(new Topic(calculus, "Derivatives", 2, 90));
        topics.save(new Topic(physics, "Momentum", 3, 60));

        assertTrue(exams.delete(calculus));

        TopicRepository reopened = new TopicRepository(databaseFile);

        assertTrue(reopened.findByExam(calculus).isEmpty());
        assertEquals(1, reopened.findByExam(physics).size());
        assertEquals("Momentum", reopened.findByExam(physics).get(0).name());
    }
}
