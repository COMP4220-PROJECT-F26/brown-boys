# Bug Fix Notes – Study Plan Rescue

## Rescheduling a missed session at the wrong time

While testing Study Plan Rescue, I noticed that a missed session could be scheduled again at the exact same time. For example, I marked a November 26 session from 5:00 to 6:00 PM as missed, but the app created replacement sessions starting at 5:00 PM.

This happened because the older version allowed future sessions to be marked as missed. The scheduling code also treated a missed session's original time as available, instead of waiting until that session had ended.

## What we changed

- **Mark missed** now works only after a planned session has ended. If the session is still in progress or hasn't started, the app shows a warning.
- **Simulate missed (demo)** lets us test a future session without recording it as a real missed session. It is saved with the separate status `SIMULATED_MISSED`.
- When rebuilding the schedule, the app starts at the later of the current time or the latest missed session's end time for that study goal during the selected week.
- This rule is applied separately to each study goal, so a missed ELEC 2141 session doesn't delay an unrelated Math session.
- Completed sessions stay as they are, and missed sessions remain in the history. The app replaces unfinished planned sessions during a full-week rescue to avoid duplicates.
- If there isn't enough time before the exam, the app shows how many minutes couldn't be scheduled.

## Manual test

We used the following example to check the fix:

1. Add a study goal for **ELEC 2141 – RC and RL Circuits**, with an exam on December 4, 2026, and a target of 120 minutes.
2. Set Thursday's available study time to **17:00–20:00** and disable the other days for this test.
3. Add a 60-minute planned session for **November 26, 2026, at 17:00**.
4. Before the session ends, try **Mark missed**. The app should reject it because the session hasn't finished.
5. Use **Simulate missed (demo)** instead. The session should show `SIMULATED MISSED`.
6. Set **Week of (Monday)** to `2026-11-23`, choose a 30-minute session size, and click **Rescue entire week**.
7. Check that the missed session remains in the table at 17:00, while the replacement sessions start at **18:00 or later**. If the available time is still in the future, the full 120 minutes can fit between 18:00 and 20:00.
8. Click **Rescue entire week** again. It should not create duplicate sessions or change completed sessions.
9. Reduce Thursday's availability to **17:00–18:00**, leaving the other days unavailable, then run rescue again. Because that time ends when the missed session ends, the app should report the remaining study time as unscheduled.
10. Close and reopen the app. The simulated missed status and the saved sessions should still appear.

These dates are from the original test. For a new live demonstration, use a future date and an exam deadline after it so the scheduler has valid future time to work with.

## Automated tests

The project includes JUnit 4 tests for this behavior:

- `SessionTransitionsTest` checks that future and in-progress sessions cannot be marked as real misses, and that the demo status works separately.
- `RescueEngineTest` checks the scheduling cutoff, different courses, insufficient availability, deadlines, and existing scheduling rules.
- `LocalStorageTest` checks that missed and simulated missed statuses are preserved after saving and reopening the app.

To run the tests with Maven installed, use:

```bash
mvn test
```

The Windows `run-windows.bat` launcher only needs JDK 17 or newer. It starts the application but doesn't automatically run the JUnit tests.

## Additional change in Version 3

Version 3 added **Rescue selected session** alongside **Rescue entire week**.

With selected rescue, we can choose one missed or simulated missed session and reschedule just that block. Existing plans for other courses stay unchanged. Each replacement keeps a link to the missed session it came from, so running the action again doesn't create duplicates. Completed replacements are also preserved.

Full-week rescue is still available when we want to reorganize all unfinished work for the selected week.

`SelectedRescueTest.java` covers selected-session behavior, repeated rescues, completed work, insufficient time, deadlines, and saving and loading older data.
