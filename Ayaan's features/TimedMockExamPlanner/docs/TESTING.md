# Testing Timed Mock Exam Planner

I used these cases while checking the backend. They can also be followed manually when testing the Swing interface.

| Test | Steps | Expected result |
| --- | --- | --- |
| Create exam | Add a course, time limit, question count, and target | Exam appears in My Exams |
| Time format | Enter `17:00` in the time field | Exam list shows `17:00`, not seconds or nanoseconds |
| Optional time | Leave start time blank | Exam list shows `Any time`; record stays that way after reopening |
| Old data compatibility | Open an existing Version 1 save | Earlier exam date/time and attempts load correctly |
| Bad input | Try 0 minutes or more than 100% target | Input is rejected |
| Start | Select an exam and start it | Countdown starts from the set limit |
| Pause and resume | Pause for 10 seconds, then resume | Paused time is not deducted |
| Early finish | Finish before the clock reaches zero | Attempt is saved as FINISHED |
| Time runs out | Use the 2-minute demo | Attempt ends as TIME_UP |
| Score | Enter 3 correct answers out of 5 questions | Shows 60% |
| Invalid score | Enter more correct than answered | Input is rejected |
| Retake | Finish an exam and start it again | Old result remains in History |
| One timer | Try starting another exam while one is running or paused | Second attempt is blocked |
| Close while running | Close and reopen while the timer is running | Countdown includes time while the app was closed |
| Close while paused | Pause, close, and reopen | Attempt is still paused with same time left |
| Save/reload | Finish and score an exam, then reopen | Exam and result remain available |
| Delete attempt | Select one finished attempt in History and confirm | Only that attempt disappears; backup created |
| Clear unscored | Create one scored and one unscored attempt, clear unscored | Only the unscored finished attempt is deleted |
| Clear history | Confirm cleanup, then type `DELETE HISTORY` | Finished attempts removed; mock exams and any active timer remain |
| Restore backup | Copy a cleanup backup to `planner-data.tsv` with the app closed | The original attempt list returns |

The Java tests are in `src/test/java`. Run them with `mvn test` from the project folder. The JUnit tests cover timer math, pause and resume, expiry, scores, retakes, input validation, and persistence.

For a COMP 4220 sprint report, attach screenshots of My Exams, Exam Timer, Results, History, and the test output from your own run. Only report tests you've actually run.
