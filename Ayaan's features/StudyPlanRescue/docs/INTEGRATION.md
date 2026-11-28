# Integrating Study Plan Rescue with the Team Project

Study Plan Rescue is currently a separate Java application. The scheduling code doesn't depend on its Swing interface, so we can connect it to the team's Study Planner without having to keep the same screens or storage setup.

## How we'll connect it

1. Add the `model` and `service` packages to the main project, or include Study Plan Rescue as a Maven module.
2. Convert the exams and topics from the main application into `WorkItem` objects. Each one needs an ID, course/topic name, exam date, required study minutes, and confidence rating.
3. Convert existing sessions into `StudySession` objects. Keep their original IDs and matching `workId` values. Generating new IDs every time we load the data would make it harder to track missed and completed sessions.
4. Convert the team's study availability into a `Map<DayOfWeek, Availability>`.
5. Call `RescueEngine.rescue(...)` to reorganize an entire week, or `RescueEngine.rescueSelected(...)` to replace one missed session.
6. Save the returned sessions using the main application's storage system, refresh the schedule on screen, and show any minutes that couldn't be scheduled.

## Example backend call

The lists and map below would come from the main application's data. This is an example of how to call the scheduler, not a complete runnable class.

```java
import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.*;
import java.time.*;
import java.util.*;

List<WorkItem> goals = /* convert the team's goals */ null;
List<StudySession> sessions = /* load saved sessions */ null;
Map<DayOfWeek, Availability> availability = /* load availability */ null;

LocalDate monday = LocalDate.now().with(DayOfWeek.MONDAY);

RescueResult result = RescueEngine.rescue(
    goals, sessions, availability, monday, LocalDateTime.now(), 30
);

List<StudySession> updatedSessions = result.sessions();
Map<String, Integer> unscheduledMinutes = result.remainingMinutes();

// Save updatedSessions through the team's storage layer,
// then refresh the interface and show unscheduledMinutes.
```

To reschedule just one missed session, use:

```java
RescueResult result = RescueEngine.rescueSelected(
    goals, sessions, availability, monday,
    LocalDateTime.now(), 30, missedSessionId
);
```

The `missedSessionId` must point to a session marked `MISSED` or `SIMULATED MISSED`. Selected rescue changes only the replacement sessions linked to that missed session; other existing plans stay as they are.

## Saving sessions correctly

The main application should use one shared source of data. If we're using SQLite, we'll connect Study Plan Rescue to that database instead of copying its standalone `LocalStorage` class and keeping two separate sets of sessions.

One field we need to preserve is `StudySession.sourceMissedSessionId()`. It links a rescued session to the missed session it came from. Ordinary sessions and older records can have an empty value. Without this link, the app may not be able to update the correct replacements when someone clicks **Rescue selected session** again or restarts the application.

The standalone version saves sessions in a TSV file. It can read the older seven-field session format and writes the newer eight-field format. That file is for the standalone app; we shouldn't import it over the team's existing data without a proper conversion.

## Testing after integration

Once the two features are connected, we'll test this flow:

1. Create an exam and a study plan.
2. Mark one session completed and another missed.
3. Run **Rescue selected session**.
4. Save the plan and reopen the application.
5. Confirm that the completed session is unchanged, the missed session is still recorded, the replacement link is saved, and other courses weren't modified.
6. Check that any study time that couldn't fit is reported correctly.

We can change the interface or database later without rewriting the main scheduling rules. The main thing is making sure both features use the same goals, sessions, and availability data.
