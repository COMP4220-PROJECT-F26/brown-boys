# Connecting Group Study Time Finder to the Main Project

Group Study Time Finder currently runs on its own. The overlap calculation is in plain Java and doesn't depend on the Swing screens, so it can be used by the team's Study Planner later.

## What we'll need to connect

1. Agree on how the main app stores courses, students, and study groups.
2. Convert that data into `StudyGroup`, `Member`, and `AvailabilitySlot` objects, or adapt the service to the team's shared models.
3. Use `TimeFinderService.find(...)` to get matching time slots.
4. When someone confirms a meeting, use `GroupStudyService.schedule(...)` to check for conflicts and create the session.
5. Save the result through the team's shared database or storage class. We shouldn't keep a second, independent copy of the same meetings once the features are integrated.

Students have a stable ID, so they can belong to different groups without being treated as two different people. A booked session keeps a snapshot of its attendee IDs. That lets the app check for booking conflicts even if someone later leaves the group.

A useful integration test would be: create a course group, add members, find a common time, book it, then verify that a second group with a shared member cannot book the same time.

## Current scope

Availability is entered manually and repeats each week. Later we could use class schedules from the Course Schedule Builder or suggest a group session from Study Plan Rescue. We don't need those integrations for this standalone version to work.
