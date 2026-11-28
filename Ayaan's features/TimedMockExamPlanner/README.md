# Timed Mock Exam Planner

This is my Timed Mock Exam Planner feature for our COMP 4220 Study Planner project. For now, it runs as a separate Java Swing app so I can test it before combining it with the rest of our team's work.

The app lets students plan practice exams, work with a countdown timer, and keep track of their results. It doesn't provide questions or grade answers automatically. Students use their own practice questions and enter their results after finishing.

## Features

- **My Exams:** Add, edit, or remove practice exams. Set a date, optional start time, time limit, number of questions, and target score.
- **Exam Timer:** Start an exam, pause or resume the countdown, track answered questions, or finish early. The exam also ends when the timer runs out.
- **Results:** Record how many questions were answered and how many were correct. The app calculates the score using the total number of exam questions and compares it with the target.
- **History:** Review previous attempts, retry an exam, or clear old test attempts.
- **Saving:** Exams, attempts, and timer status are saved locally and loaded again when the app starts.

There's also an **Add 2-minute demo exam** button for quickly testing the timer.

## Running the app on Windows

You'll need JDK 17 or newer. To check whether it's installed, open Command Prompt and run:

```cmd
java -version
javac -version
```

Then:

1. Extract the project ZIP.
2. Open the `TimedMockExamPlanner` folder.
3. Double-click `run-windows.bat`.
4. The script compiles the Java files and opens the app.

You don't need Maven just to run the desktop app. The launcher also works if the folder path contains spaces.

## Quick test

1. In **My Exams**, click **Add 2-minute demo exam**.
2. Select `DEMO 101` and click **Start selected exam**.
3. In **Exam Timer**, enter `4` in **Answered so far** and click **Save progress**. Make sure the displayed count updates before finishing.
4. Try **Pause** and **Resume** to check that the countdown stops and continues properly.
5. Click **Finish exam**, or let the timer reach zero.
6. In **Results**, click **Record / update score**. Enter `4` answered and `3` correct.
7. The score should be **60%**, since 3 out of the exam's 5 questions were correct. This is below the demo target of 70%.
8. Check **History**, then close and reopen the app to make sure the attempt was saved.

A running timer keeps counting if you close the app. If you pause first, it stays paused. If the time expires while the app is closed, the attempt is marked `TIME_UP` when you reopen it. You can still enter a score afterward.

## Planned exam time

The start time is optional. You can enter a time like `17:00`, or leave it blank and the exam list will show **Any time**. The planned date is still required.

The countdown starts when you click **Start selected exam**, not automatically at the planned date or time. The time field is only there to help plan when to practice.

## Clearing exam history

The **History** tab has three cleanup options:

- **Delete selected attempt:** Remove one finished or timed-out attempt.
- **Clear unscored:** Remove finished attempts that don't have a score recorded.
- **Clear history:** Remove all finished and timed-out attempts, while keeping the mock exams themselves.

The app asks for confirmation before deleting anything. **Clear history** also requires typing `DELETE HISTORY`. A backup is made before a deletion, and running or paused attempts aren't removed by history cleanup.

Removing an exam from **My Exams** also removes its attempts, so the app asks for confirmation and creates a backup for that as well.

## Saved files and backups

The app stores its data separately from Study Plan Rescue:

```text
%USERPROFILE%\.timed-mock-exam-planner\planner-data.tsv
```

Backups are saved in the `backups` folder beside that file. To restore one:

1. Close the app.
2. Open `%USERPROFILE%\.timed-mock-exam-planner\backups`.
3. Copy the backup you want into the parent `.timed-mock-exam-planner` folder.
4. Rename the existing `planner-data.tsv` first if you want to keep it, then rename the copied backup to `planner-data.tsv`.
5. Reopen the app.

## Opening the project in Eclipse

Import the folder using **File > Import > Maven > Existing Maven Projects**, and select the folder containing `pom.xml`.

Run this class as a Java Application:

```text
ca.uwindsor.studyplanner.mockexam.ui.MockExamApp
```

To run the JUnit 4 tests, open a terminal in the project folder and use:

```bash
mvn test
```

Maven may need to download the test dependencies the first time. You can also use `mvn exec:java` to launch the app.

## Main code files

| File | What it's used for |
| --- | --- |
| `model/MockExam.java` | Exam details |
| `model/ExamAttempt.java` | Progress and results for an attempt |
| `service/ExamTimer.java` | Countdown and score calculations |
| `service/MockExamService.java` | Starting, pausing, finishing, and scoring attempts |
| `storage/LocalStorage.java` | Saving and loading data |
| `ui/MockExamApp.java` | Swing interface |
| `src/test/java/` | JUnit tests |

There are more test steps in `docs/TESTING.md`, and `docs/INTEGRATION.md` explains how this feature could connect to the group's application.

## Adding it to the group project

For now, I'm keeping my features in separate folders:

```text
brown-boys/
└── Ayaan's features/
    ├── StudyPlanRescue/
    └── TimedMockExamPlanner/
```

This avoids replacing the team's existing `src`, `README.md`, or `pom.xml` files. Once we agree on how to share exam IDs and saved data, we can connect the backend to the main Study Planner.

## Current limitations

The app doesn't include its own question bank, automatic grading, online accounts, or multiplayer exams. Only one exam can be running or paused at a time. It's still a standalone feature, so integration with the team's main application is a separate step.
