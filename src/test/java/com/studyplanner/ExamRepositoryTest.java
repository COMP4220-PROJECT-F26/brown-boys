package com.studyplanner;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.Assert.*;

public class ExamRepositoryTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T12:00:00Z"),
            ZoneOffset.UTC);

    private Path databaseFile() {
        return folder.getRoot().toPath().resolve("test.db");
    }

    @Test
    public void newDatabaseHasNoExams() throws Exception {
        ExamRepository repository = new ExamRepository(databaseFile());

        assertTrue(repository.findAll().isEmpty());
    }

    @Test
    public void savesAndReloadsExamWithApostrophe() throws Exception {
        Path file = databaseFile();
        ExamRepository repository = new ExamRepository(file);

        long id = repository.save(new Exam(
                "O'Brien's Calculus",
                LocalDate.of(2030, 11, 20),
                CLOCK));

        ExamRepository reopened = new ExamRepository(file);
        var exams = reopened.findAll();

        assertEquals(1, exams.size());
        assertTrue(id > 0);
        assertEquals(id, exams.get(0).id());
        assertEquals("O'Brien's Calculus", exams.get(0).name());
        assertEquals(
                LocalDate.of(2030, 11, 20),
                exams.get(0).examDate());
    }

    @Test
    public void keepsBothExamsAndListsEarlierExamFirst() throws Exception {
        ExamRepository repository = new ExamRepository(databaseFile());

        long laterId = repository.save(new Exam(
                "Calculus",
                LocalDate.of(2030, 11, 25),
                CLOCK));

        long earlierId = repository.save(new Exam(
                "Physics",
                LocalDate.of(2030, 11, 20),
                CLOCK));

        var exams = repository.findAll();

        assertEquals(2, exams.size());
        assertNotEquals(laterId, earlierId);
        assertEquals(earlierId, exams.get(0).id());
        assertEquals(laterId, exams.get(1).id());
    }
}
