package ca.uwindsor.studyplanner.mockexam.service;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Predicate;

/** Exam, attempt and timer operations. No Swing dependencies. */
public final class MockExamService {
    private final LocalStorage storage;
    private final List<MockExam> exams;
    private final List<ExamAttempt> attempts;

    public MockExamService(LocalStorage storage) throws IOException {
        this.storage = Objects.requireNonNull(storage);
        PlannerData initial = storage.load();
        exams = new ArrayList<>(initial.exams());
        attempts = new ArrayList<>(initial.attempts());
        if (attempts.stream().filter(a -> a.status().isActive()).count() > 1) {
            throw new IOException("More than one unfinished timer found in the save file.");
        }
    }

    public synchronized PlannerData snapshot() { return new PlannerData(exams, attempts); }
    private void save() throws IOException { storage.save(snapshot()); }

    public synchronized MockExam getExam(String id) {
        return exams.stream().filter(e -> e.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Exam not found."));
    }
    public synchronized ExamAttempt getAttempt(String id) {
        return attempts.stream().filter(a -> a.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Attempt not found."));
    }
    public synchronized Optional<ExamAttempt> activeAttempt() {
        return attempts.stream().filter(a -> a.status().isActive()).findFirst();
    }

    public synchronized MockExam addExam(String course, String title, LocalDateTime scheduled,
            int duration, int questions, int target) throws IOException {
        return addExam(course, title, scheduled, duration, questions, target, true);
    }

    public synchronized MockExam addExam(String course, String title, LocalDateTime scheduled,
            int duration, int questions, int target, boolean hasScheduledTime) throws IOException {
        MockExam exam = new MockExam(UUID.randomUUID().toString(), course.trim(), title.trim(),
                scheduled, duration, questions, target, hasScheduledTime);
        exams.add(exam);
        save();
        return exam;
    }
    public synchronized void updateExam(MockExam changed) throws IOException {
        MockExam original = getExam(changed.id());
        if (attempts.stream().anyMatch(a -> a.examId().equals(changed.id())) &&
                (original.durationMinutes() != changed.durationMinutes() ||
                 original.questionCount() != changed.questionCount())) {
            throw new IllegalArgumentException("Duration and question count cannot change once an exam has attempts.");
        }
        exams.set(exams.indexOf(original), changed);
        save();
    }
    public synchronized void deleteExam(String examId) throws IOException {
        getExam(examId);
        if (attempts.stream().anyMatch(a -> a.examId().equals(examId) && a.status().isActive())) {
            throw new IllegalStateException("Finish or pause and finish the active attempt before removing this exam.");
        }
        storage.backup();
        exams.removeIf(e -> e.id().equals(examId));
        attempts.removeIf(a -> a.examId().equals(examId));
        save();
    }

    public synchronized ExamAttempt start(String examId, Instant now) throws IOException {
        MockExam exam = getExam(examId);
        synchronize(now);
        if (activeAttempt().isPresent()) {
            throw new IllegalStateException("Finish the current exam before starting another attempt.");
        }
        ExamAttempt created = new ExamAttempt(UUID.randomUUID().toString(), exam.id(),
                AttemptStatus.RUNNING, now, now, 0, 0, null, null);
        attempts.add(created);
        save();
        return created;
    }

    private void replace(ExamAttempt previous, ExamAttempt next) { attempts.set(attempts.indexOf(previous), next); }

    public synchronized boolean synchronize(Instant now) throws IOException {
        boolean changed = false;
        for (int i=0; i<attempts.size(); i++) {
            ExamAttempt a = attempts.get(i);
            if (a.status() == AttemptStatus.RUNNING) {
                MockExam exam = getExam(a.examId());
                long cap = exam.durationMinutes() * 60L;
                if (ExamTimer.elapsedSeconds(exam, a, now) >= cap) {
                    long remainingAtRunStart = Math.max(0L, cap - a.savedElapsedSeconds());
                    Instant deadline = a.runningSince().plusSeconds(remainingAtRunStart);
                    attempts.set(i, new ExamAttempt(a.id(), a.examId(), AttemptStatus.TIME_UP,
                            a.startedAt(), null, cap, a.answered(), a.correct(), deadline));
                    changed = true;
                }
            }
        }
        if (changed) save();
        return changed;
    }
    public synchronized void pause(String id, Instant now) throws IOException {
        synchronize(now);
        ExamAttempt a = getAttempt(id);
        if (a.status() != AttemptStatus.RUNNING) throw new IllegalStateException("This timer is not running.");
        long elapsed = ExamTimer.elapsedSeconds(getExam(a.examId()), a, now);
        replace(a, new ExamAttempt(a.id(), a.examId(), AttemptStatus.PAUSED, a.startedAt(),
                null, elapsed, a.answered(), null, null));
        save();
    }
    public synchronized void resume(String id, Instant now) throws IOException {
        ExamAttempt a = getAttempt(id);
        if (a.status() != AttemptStatus.PAUSED) throw new IllegalStateException("This timer isn't paused.");
        replace(a, new ExamAttempt(a.id(), a.examId(), AttemptStatus.RUNNING, a.startedAt(),
                now, a.savedElapsedSeconds(), a.answered(), null, null));
        save();
    }
    public synchronized void updateAnswered(String id, int answered, Instant now) throws IOException {
        synchronize(now);
        ExamAttempt a = getAttempt(id);
        if (!a.status().isActive()) throw new IllegalStateException("This attempt is already finished.");
        MockExam exam = getExam(a.examId());
        if (answered < 0 || answered > exam.questionCount()) {
            throw new IllegalArgumentException("Answered questions must be between 0 and " + exam.questionCount() + ".");
        }
        replace(a, new ExamAttempt(a.id(), a.examId(), a.status(), a.startedAt(),
                a.runningSince(), a.savedElapsedSeconds(), answered, null, null));
        save();
    }
    public synchronized void finish(String id, Instant now) throws IOException {
        synchronize(now);
        ExamAttempt a = getAttempt(id);
        if (!a.status().isActive()) throw new IllegalStateException("This attempt has already finished.");
        long elapsed = ExamTimer.elapsedSeconds(getExam(a.examId()), a, now);
        replace(a, new ExamAttempt(a.id(), a.examId(), AttemptStatus.FINISHED, a.startedAt(),
                null, elapsed, a.answered(), null, now));
        save();
    }
    public synchronized void recordScore(String id, int answered, int correct) throws IOException {
        ExamAttempt a = getAttempt(id);
        MockExam exam = getExam(a.examId());
        if (a.status().isActive()) throw new IllegalStateException("Finish this attempt before scoring it.");
        if (answered < 0 || answered > exam.questionCount() || correct < 0 || correct > answered) {
            throw new IllegalArgumentException("Use a valid number of answered and correct questions.");
        }
        replace(a, new ExamAttempt(a.id(), a.examId(), a.status(), a.startedAt(), null,
                a.savedElapsedSeconds(), answered, correct, a.finishedAt()));
        save();
    }

    /** Removes one finished attempt. A running or paused attempt is never deleted. */
    public synchronized int deleteFinishedAttempt(String attemptId) throws IOException {
        ExamAttempt attempt = getAttempt(attemptId);
        if (attempt.status().isActive()) {
            throw new IllegalStateException("Finish or let this attempt expire before deleting it.");
        }
        return deleteHistoryMatching(a -> a.id().equals(attemptId));
    }

    /** Deletes finished attempts that do not have a recorded score. */
    public synchronized int clearUnscoredHistory() throws IOException {
        return deleteHistoryMatching(a -> !a.status().isActive() && !a.hasScore());
    }

    /** Deletes only finished / timed-out attempts, keeping all exam definitions. */
    public synchronized int clearFinishedHistory() throws IOException {
        return deleteHistoryMatching(a -> !a.status().isActive());
    }

    private int deleteHistoryMatching(Predicate<ExamAttempt> criterion) throws IOException {
        List<ExamAttempt> keep = new ArrayList<>();
        for (ExamAttempt attempt : attempts) if (!criterion.test(attempt)) keep.add(attempt);
        int deleted = attempts.size() - keep.size();
        if (deleted == 0) return 0;
        // Backup first, then persist the proposed state before updating memory.
        storage.backup();
        storage.save(new PlannerData(exams, keep));
        attempts.clear();
        attempts.addAll(keep);
        return deleted;
    }

}
