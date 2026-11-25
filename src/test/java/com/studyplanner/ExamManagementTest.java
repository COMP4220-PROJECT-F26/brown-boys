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

public class ExamManagementTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2030-11-18T12:00:00Z"),
            ZoneOffset.UTC);

    private Path databaseFile() {
        return folder.getRoot().toPath().resolve("test.db");
    }

    private Exam exam(String name, int day) {
        return new Exam(name, LocalDate.of(2030, 11, day), CLOCK);
    }

    @Test
    public void editingChangesOnlySelectedExamAndPersists() throws Exception {
        Path file = databaseFile();
        ExamRepository repository = new ExamRepository(file);

        long firstId = repository.save(exam("Calculus", 20));
        long secondId = repository.save(exam("Calculus", 21));

        assertTrue(repository.update(
                firstId, exam("Calculus Final", 25)));

        var saved = new ExamRepository(file).findAll();

        assertEquals(2, saved.size());

        var edited = saved.stream()
                .filter(item -> item.id() == firstId)
                .findFirst().orElseThrow();

        var untouched = saved.stream()
                .filter(item -> item.id() == secondId)
                .findFirst().orElseThrow();

        assertEquals("Calculus Final", edited.name());
        assertEquals(LocalDate.of(2030, 11, 25), edited.examDate());

        assertEquals("Calculus", untouched.name());
        assertEquals(LocalDate.of(2030, 11, 21), untouched.examDate());
    }

    @Test
    public void deletingRemovesOnlySelectedExamAndPersists() throws Exception {
        Path file = databaseFile();
        ExamRepository repository = new ExamRepository(file);

        long firstId = repository.save(exam("Calculus", 20));
        long secondId = repository.save(exam("Physics", 21));

        assertTrue(repository.delete(firstId));

        var remaining = new ExamRepository(file).findAll();

        assertEquals(1, remaining.size());
        assertEquals(secondId, remaining.get(0).id());
        assertEquals("Physics", remaining.get(0).name());
    }

    @Test
    public void unknownIdDoesNotChangeExistingExams() throws Exception {
        ExamRepository repository = new ExamRepository(databaseFile());

        repository.save(exam("Calculus", 20));
        var before = repository.findAll();

        assertFalse(repository.update(99999, exam("Changed", 25)));
        assertFalse(repository.delete(99999));

        assertEquals(before, repository.findAll());
    }
}
