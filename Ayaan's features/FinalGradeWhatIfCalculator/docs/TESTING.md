# Final Grade What-If Calculator – Test Notes

## Manual Test – ELEC 2141

We can use ELEC 2141 to check if the calculator is working correctly.

1. Create a course called `ELEC 2141`.
2. Add three assessments:
   - Assignments: 20% weight, 85% actual grade
   - Midterm: 30% weight, 70% actual grade
   - Final Exam: 50% weight, leave the actual grade blank
3. Check that the current average shows `76%` and the course points earned show `38`.
4. Enter `80` as the predicted final exam grade. The overall prediction should be `78%`.
5. Set the target course grade to `80%` and select the Final Exam to calculate the required mark. It should show `84%`.
6. Save the prediction as `Expected`. Then change the predicted final exam grade to `60` and reload the saved scenario. It should return to `80` without changing any actual grades.
7. Close and reopen the application to make sure the course information and saved scenario are still there.

## Additional Tests

We should also check the following situations:

- Enter `0` as an actual grade and make sure it counts as graded work. Leaving the grade blank should mean it hasn't been graded yet.
- Try adding assessment weights that total more than 100%. The application should reject the change.
- Enter weights totaling only 80%. The calculator should indicate that the grading breakdown is incomplete.
- Set a target grade that isn't possible with the marks remaining. The application should explain that the target can't be reached.
- Add two assessments without actual grades. Try calculating the required mark for one without predicting the other. The calculator should ask for the missing prediction.
- Add multiple assignments under the same category and check that each assignment keeps its own weight.
- Try entering grades below 0%, above 100%, or letters instead of numbers. The application should reject these values.
- Save a scenario and then remove one of its assessments. Check that the scenario no longer includes the deleted assessment.
- Delete a saved scenario and make sure the actual course grades don't change. Check that a backup was created.
- Delete a course and confirm that its assessments and saved scenarios are also removed after confirmation.
- Move the project into a folder with spaces in its path and run `run-windows.bat` to check that the application still launches.

## Automated Tests

The project includes JUnit 4 tests in the `src/test/java` folder.

These tests cover weighted grade calculations, missing grades versus actual zeros, predicted final grades, impossible targets, multiple assignments, input validation, saved scenarios, and local storage.

To run the tests, open a terminal in the project folder and enter:

```bash
mvn test
```

Maven needs to be installed to run these tests.