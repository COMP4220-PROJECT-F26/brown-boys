# Connecting Timed Mock Exam Planner to our Study Planner

This feature currently runs on its own, but the timer and result calculations are regular Java classes. The Swing screen isn't required to use the backend.

## How we can connect it

1. Add the `model` and `service` packages to the shared project, or include this folder as a Maven module.
2. Decide how mock exams relate to the courses and exams already stored in Ammar's part of the application. Use stable IDs so previous attempts don't lose their exam link.
3. Connect exam creation and exam history to the team's shared database instead of keeping two copies of the same data.
4. Use `MockExamService` to start attempts, pause/resume, record answered questions, finish, and save results.
5. Use `ExamTimer.remainingSeconds(...)` to display the countdown. The timer should be calculated from timestamps, not how many times the screen redraws.
6. Add an integration test: create an exam, start an attempt, pause, resume, finish, save, reopen, and check that the result is still there.

## Examples of the backend methods

```java
// Assume `service`, `examId`, and `attemptId` are available.
ExamAttempt attempt = service.start(examId, Instant.now());
service.updateAnswered(attempt.id(), 8, Instant.now());
service.pause(attempt.id(), Instant.now());
service.resume(attempt.id(), Instant.now());
service.finish(attempt.id(), Instant.now());
service.recordScore(attempt.id(), 18, 15);
```

Each method throws an exception when the operation is invalid, such as starting a second timer or recording more correct answers than answered questions. The interface should show those errors rather than silently ignoring them.

## Storage

The standalone app saves to `~/.timed-mock-exam-planner/planner-data.tsv`. This is separate from Study Plan Rescue's save data. We shouldn't copy both local storage classes into the combined application. Instead, the team should use one shared data layer and adapt the saved `MockExam` and `ExamAttempt` fields to it.

We also need to decide whether the team's Mistake Tracker will eventually receive question-level mistakes from mock exams. This version only records total correct/answered counts, so question-level integration would be a separate task.

## Version 2 notes

A mock exam can have an optional planned start time. The `MockExam` model now includes `hasScheduledTime()` alongside `scheduledFor()`. When the time is omitted, `scheduledFor()` stores midnight as a placeholder and `hasScheduledTime()` is `false`; this is different from someone explicitly choosing midnight. Preserve that flag if the team moves to a shared database. The local TSV reader still supports Version 1 records without the flag.

The History cleanup actions delete only completed/timed-out attempts, not exam definitions or running timers. They make a backup before saving. If the team uses a shared repository, these safeguards will need equivalent support there.
