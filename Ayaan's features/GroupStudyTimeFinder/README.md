# Group Study Time Finder

Group Study Time Finder is my part of our COMP 4220 Study Planner project. I made it as a separate Java Swing app so I could get it working and test it before we combine it with the rest of the team's project.

It helps a study group find a time when everyone is free. We enter each member's availability, choose how long we want to meet, and the app shows the times that work. We can then book a study session and keep track of it.

## What it can do

- **Study Groups:** Create a group for a course, add members, and edit or remove groups.
- **Availability:** Enter each member's free times for different days of the week. A member can have more than one time window on the same day.
- **Find Times:** Pick a group, date range, and meeting length to see when everyone is available.
- **Sessions:** Book a suggested time, add a topic, and edit, cancel, or remove meetings.
- **Saving:** Groups, availability, and meetings are saved locally and loaded again when the app opens.

The app matches members across groups by name. For example, if Ammar is in two groups, a meeting booked for him in one group also blocks that time in the other. This means names need to be entered consistently.

## Running the app

You'll need **JDK 17 or newer**. You can check your Java installation in Command Prompt:

```cmd
java -version
javac -version
```

On Windows:

1. Extract the project ZIP.
2. Open the `GroupStudyTimeFinder` folder.
3. Double-click `run-windows.bat`.

The script compiles the Java code and starts the app. Maven isn't required to run it this way, and the launcher works with folder paths containing spaces.

## Using Group Study Time Finder

1. In **Study Groups**, click **Add group** and enter the group name and course.
2. Select the group and use **Add member** to add everyone who's joining.
3. Open **Availability** and enter the days and times when each person is free. You can add several time ranges for the same day.
4. In **Find Times**, choose the group, a date range, and how long the session should be. Click **Find common times**.
5. Select one of the suggestions, click **Schedule selected time**, and enter what you'll be studying.
6. Open **Sessions** to see the booking or to edit or cancel it.

The app doesn't add any sample groups. If you used an older version and still have the example group saved, you can remove it from **Study Groups** using **Remove group**. It asks you to confirm and makes a backup first.

## How it finds a time

The program compares everyone's available time ranges and looks for overlaps long enough for the meeting. It also checks whether anyone is already booked for another study session, even in a different group.

It only suggests future times, and meetings can't overlap an existing booking or run past midnight. If there isn't a time that works, the app tells you instead of offering a slot that doesn't fit.

Cancelled meetings stay in the session list but no longer block that time. A meeting also keeps its original attendee list if the group's membership changes later.

## Saving data and backups

The app saves its data here:

```text
%USERPROFILE%\.group-study-time-finder\planner-data.tsv
```

Before deleting a group, removing a member or availability, or cancelling or deleting a meeting, it asks for confirmation and saves a backup in:

```text
%USERPROFILE%\.group-study-time-finder\backups
```

Installing a newer version doesn't clear existing data. To restore a backup, close the app, keep a copy of the current `planner-data.tsv`, then copy the backup into the main `.group-study-time-finder` folder and rename it to `planner-data.tsv`.

## Opening it in Eclipse

Go to **File > Import > Maven > Existing Maven Projects** and select the folder with `pom.xml`.

Run this class as a Java Application:

```text
ca.uwindsor.studyplanner.group.ui.GroupStudyApp
```

If Maven is installed, you can run the JUnit tests with:

```cmd
mvn test
```

You can also start the app with `mvn exec:java`. Maven might download dependencies the first time.

## Main files

| File | Purpose |
| --- | --- |
| `model/StudyGroup.java` | Group details and membership |
| `model/Member.java` | Student records shared across groups |
| `model/AvailabilitySlot.java` | Weekly free-time windows |
| `model/GroupSession.java` | Planned and cancelled meetings |
| `service/TimeFinderService.java` | Finds common times and checks conflicts |
| `service/GroupStudyService.java` | Handles groups, availability, and bookings |
| `storage/LocalStorage.java` | Saves data and creates backups |
| `ui/GroupStudyApp.java` | Swing interface |
| `src/test/java/` | JUnit tests |

More test cases are in `docs/TESTING.md`. The `docs/INTEGRATION.md` file has notes on connecting this feature to the main Study Planner.

## Group repository

I'm keeping my features in separate folders for now:

```text
brown-boys/
└── Ayaan's features/
    ├── StudyPlanRescue/
    ├── TimedMockExamPlanner/
    └── GroupStudyTimeFinder/
```

This keeps my code separate from the team's main `src` folder until we're ready to integrate it. I'll use the `feature/group-study-time-finder` branch for this feature.

## Current limitations

This is still a local desktop app. One person has to enter everyone's availability; group members can't sign in or update their own schedules from different computers. Availability repeats each week, and each meeting has one continuous time slot. We can look into connecting class schedules or calendars after the feature is added to the main project.
