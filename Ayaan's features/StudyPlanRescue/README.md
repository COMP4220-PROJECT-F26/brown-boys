# Study Plan Rescue

**COMP 4220 – Study Planner Project | Version 4**

Study Plan Rescue is the part of our Study Planner project that helps students catch up when they miss a study session. Instead of starting their schedule over, they can move unfinished work into free time before their exam.

This feature currently runs as a separate Java desktop application. It uses Java Swing for the interface and Java for the scheduling logic. We plan to connect it with the team's Exam Study Planner later.

## Features

- Create study goals with a course, topic, exam date, study-time target, and confidence rating.
- Set the times you are available to study each day of the week.
- Add study sessions and mark them as completed or missed.
- Reschedule one missed session without changing other courses, or rebuild the remaining study plan for a whole week.
- Filter sessions by course, status, date, or a search term.
- Remove old or test sessions using cleanup options with confirmation and a backup.
- Save study goals, sessions, and availability locally so they are still there when you reopen the app.

The scheduler avoids overlapping sessions, past time slots, and times on or after an exam. It prioritizes earlier exams, then topics with lower confidence if exam dates are the same. If some work cannot fit, the app shows how many minutes are still unscheduled.

## Requirements

- **Java JDK 17 or newer.** Check with `java -version` and `javac -version`.
- **Maven** to run the automated JUnit 4 tests or launch the project through Maven. Maven is not needed for the Windows batch launcher.

Maven may need internet access the first time it downloads project dependencies.

## Running the application

### Windows

1. Extract the project ZIP.
2. Open the `StudyPlanRescue` folder.
3. Double-click `run-windows.bat` (it may appear as `run-windows` if file extensions are hidden).
4. The script compiles the Java code and opens the Study Plan Rescue window.

The launcher also works when the folder path contains spaces.

### Eclipse

1. In Eclipse, go to **File → Import → Maven → Existing Maven Projects**.
2. Select the folder containing `pom.xml` and finish importing.
3. Run `ca.uwindsor.studyplanner.rescue.ui.RescueApp` as a **Java Application**.

### Maven

From the project folder, run:

```bash
mvn clean test
mvn exec:java
```

## Using Study Plan Rescue

1. In **Study goals**, add a course, topic, exam date, required minutes, and confidence rating.
2. In **Weekly availability**, enter your available start and end times and click **Save availability**.
3. In **Study sessions**, add the sessions you plan to complete.
4. If a session has ended and you did not complete it, select it and click **Mark missed**. For testing a future session, use **Simulate missed (demo)** instead.
5. Enter the Monday of the week you want to plan and choose a session size.
6. Choose one of the two rescue options below.

### Rescue selected session

Select a row marked `MISSED` or `SIMULATED MISSED`, then click **Rescue selected session**. The app tries to replace that missed block in available time. Other courses and unrelated planned sessions stay as they are.

For example, if you miss a 60-minute session from 5:00–6:00 PM and have free time from 6:00–7:00 PM, the app can create two 30-minute sessions at 6:00 and 6:30 PM. Replacements never start before the missed session ends or before the current time. If your goal already has enough completed or planned time, the app will not add extra sessions.

Running selected rescue again does not create duplicate replacements. Completed replacement sessions stay completed.

### Rescue entire week

Click **Rescue entire week** at the top of the window to rebuild unfinished planned work for all study goals during the selected Monday–Sunday week. This can move sessions from several courses.

Completed sessions and missed-session history are kept. Planned sessions outside the selected week are not rebuilt. If there is not enough availability, the remaining minutes are shown rather than scheduled past an exam deadline.

For more details about the two options, see [Rescue Modes](docs/RESCUE_MODES.md).

## Filtering and cleaning up sessions

Version 4 adds filters in the **Study sessions** tab:

- **Course/goal:** Show one course or all courses.
- **Status:** Show planned, completed, missed, or simulated-missed sessions.
- **Dates:** Show all sessions, upcoming planned sessions, or past sessions.
- **Search:** Find a course or topic by typing part of its name.
- **Reset filters:** Return to the full list. The `Showing X / Y` label tells you how many rows are visible.

Filters only change what is displayed; they do not remove or edit saved sessions.

If you want to delete sessions, use **Cleanup sessions...**. The available options are:

1. **Simulated misses and unfinished replacements:** Removes demo-missed sessions and their linked planned replacements. Completed replacements are kept. Some replacements from older full-week rescues may not be linked and therefore may remain.
2. **Past unfinished planned sessions:** Removes planned sessions whose scheduled end time has passed.
3. **Currently visible sessions:** Removes sessions matching your active filters. Check the list first because it may include completed work.
4. **All sessions:** Clears session history but keeps study goals and weekly availability.

The app shows how many sessions would be removed and asks you to confirm. Deleting completed sessions or all sessions requires an extra typed confirmation (`DELETE` or `DELETE ALL`). **A timestamped backup is saved before any cleanup is applied.** Nothing is removed if you cancel.

## Saved data and backups

On Windows, the main save file is:

```text
%USERPROFILE%\.study-plan-rescue\planner-data.tsv
```

Cleanup backups are stored in:

```text
%USERPROFILE%\.study-plan-rescue\backups\
```

To restore a backup, close the application, rename the current `planner-data.tsv` if you want to keep a copy, and copy the chosen backup into the main `.study-plan-rescue` folder. Rename the copied file to `planner-data.tsv`, then reopen the app.

Version 4 can read saved plans from earlier versions, including older session records. Installing the new version does not clear your existing data. Be careful with **Load example**: it replaces your current study data after asking for confirmation.

On macOS and Linux, the save file is located at `~/.study-plan-rescue/planner-data.tsv`.

## Project structure

| File | Purpose |
|---|---|
| `model/WorkItem.java` | Study goal details |
| `model/StudySession.java` | Study session details and status |
| `model/Availability.java` | Weekly availability |
| `service/RescueEngine.java` | Rescheduling logic |
| `service/RescueResult.java` | Results and unscheduled minutes |
| `service/SessionFilters.java` | Session filtering |
| `service/SessionCleanup.java` | Cleanup previews and session removal |
| `storage/LocalStorage.java` | Local file saving and loading |
| `ui/RescueApp.java` | Swing interface |
| `src/test/java/` | JUnit 4 tests |

The Java source files are under `src/main/java/ca/uwindsor/studyplanner/rescue/`.

## Testing and GitHub

Run the unit tests with:

```bash
mvn test
```

The tests cover missed and completed sessions, scheduling conflicts, exam deadlines, duplicate prevention, session filtering, cleanup, and saving/loading data. There are also manual testing steps in [Bug Fix Notes](docs/BUGFIX_NOTES.md).

The project includes a GitHub Actions workflow (`.github/workflows/java-ci.yml`) that runs the Maven tests on pushes and pull requests. For the team repository, changes should go into a feature branch such as `feature/study-plan-rescue`, then be reviewed in a pull request before merging.

## Current limitations

Study Plan Rescue is still a standalone feature, so it has not been connected to the team's main Study Planner application yet. Weekly availability supports one start/end window per day, and data is stored in a local TSV file rather than the team's final shared storage system. It also does not have accounts or cloud syncing.

Our next step is to connect the scheduling logic with the Exam Study Planner and test both features together. The integration notes are in [Integration Guide](docs/INTEGRATION.md).
