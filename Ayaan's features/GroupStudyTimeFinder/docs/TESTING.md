# Group Study Time Finder – Test Notes

These are the main checks for the first version of the Group Study Time Finder.

## Manual test: common study times

Start with a new group and enter availability manually:

1. Create a group called `ELEC 2141 Exam Prep` for course `ELEC 2141`, then add two members: Ayaan, Ammar.
2. In **Availability**, enter these weekly time windows:

   | Member | Monday | Tuesday |
   | --- | --- | --- |
   | Ayaan | 17:00–19:00 | 18:00–20:00 |
   | Ammar | 18:00–20:00 | 19:00–21:00 |

3. In **Find Times**, search a future week that contains both Monday and Tuesday and choose a **60-minute** session. Tuesday 19:00–20:00 should appear; Monday should not.
4. Change to **30 minutes**. Monday 18:30–19:00 should be available.
5. Book Tuesday 19:00–20:00 and search again. That hour should no longer appear.
6. In **Sessions**, cancel that meeting and search again. The time should become available.

These are test entries you create yourself; the application no longer has an **Add example group** button.

## Other things to check

- Add a student to a second group using the same name. A meeting booked for that student in the first group should block the overlapping time in the second group.
- Add two separate availability windows for one student on the same day. The finder should consider both windows.
- Try scheduling a meeting when a member is unavailable. The app should reject it.
- Try entering an end time before a start time. The app should reject it.
- Try adding a student to the same group twice. The app should reject the duplicate.
- Close and reopen the app. Groups, availability and meetings should still appear.
- Delete a meeting after confirming. A backup should appear under `.group-study-time-finder/backups`.

## Automated tests

Run `mvn test` from the project folder. JUnit 4 tests cover the overlap calculation, booking conflicts, date limits, duplicate members, cancellation, saving/loading, and backups.

The Windows launcher starts the app; it does not run the JUnit tests automatically.
