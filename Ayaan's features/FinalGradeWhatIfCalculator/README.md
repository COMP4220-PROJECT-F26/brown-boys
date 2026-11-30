# Final Grade What-If Calculator

This is my fourth feature for our COMP 4220 Study Planner project. I made it using Java Swing, and it currently runs separately until we combine it with the rest of our team's application.

The calculator lets students track their course grades and see how different marks on upcoming assignments or exams could affect their final grade.

## Features

- **My Courses:** Add, edit, or remove courses.
- **Grade Breakdown:** Enter assessments, their weights, and actual marks.
- **What-If Calculator:** Try different grades and calculate what mark is needed to reach a target.
- **Saved Scenarios:** Save and compare different grade predictions.
- **Local Storage:** Automatically saves courses, grades, and scenarios.

## How to Run

Java JDK 17 or newer is required.

1. Extract the project ZIP.
2. Open the `FinalGradeWhatIfCalculator` folder.
3. Double-click `run-windows.bat`.

The application will compile and open automatically.

## Example

For an ELEC 2141 course:

| Assessment | Weight | Grade |
|---|---:|---:|
| Assignments | 20% | 85% |
| Midterm | 30% | 70% |
| Final Exam | 50% | Not graded |

The current average is 76%. If the student gets 80% on the final exam, their overall grade would be 78%.

To finish with 80% overall, they would need 84% on the final exam.

Students can save these predictions without changing their actual marks.

## Saving Data

The application saves information locally at:

`%USERPROFILE%\.final-grade-whatif-calculator\planner-data.tsv`

Backups are created before deleting important data.

## Testing

The project includes JUnit 4 tests for grade calculations, invalid inputs, saved scenarios, and data storage.

To run the tests using Maven:

```bash
mvn test
```

Additional test cases are available in `docs/TESTING.md`.

## Project Integration

For now, this feature is stored separately in:

`brown-boys/Ayaan's features/FinalGradeWhatIfCalculator/`

We plan to connect it to the team's main Study Planner after testing all the features.

## Limitations

The calculator doesn't connect to Brightspace or automatically retrieve grades. Students must enter their own marks and assessment weights.