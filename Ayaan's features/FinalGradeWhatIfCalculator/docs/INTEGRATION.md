# Connecting the grade calculator to the team project

The grade calculations don't depend on the Swing interface. We can move the `model` and `service` packages into the team's Study Planner or make this folder a Maven module.

The team will need a consistent course ID across the different features. Before integrating, we should decide whether the course list comes from Ammar's planner or from a shared storage layer.

The main calculation methods are:

```java
GradeCalculator.current(assessments);
GradeCalculator.project(assessments, predictedGrades);
GradeCalculator.required(assessments, predictedGrades, assessmentId, targetGrade);
```

Here, `assessments` is a list of `Assessment` objects for one course, and `predictedGrades` maps unfinished assessment IDs to hypothetical percentages.

When we integrate this into the main app, we should keep the difference between an ungraded assessment (`null`) and a real grade of zero. Scenario predictions should also stay separate from recorded marks. If we switch to SQLite or another shared database, `LocalStorage` can be replaced while keeping the calculation service.

After integration, test creating a course, adding weighted assessments, setting a what-if grade, saving and loading a scenario, then reopening the planner. The original grades should still be unchanged.
