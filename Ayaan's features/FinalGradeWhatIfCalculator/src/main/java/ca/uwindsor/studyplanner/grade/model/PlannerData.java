package ca.uwindsor.studyplanner.grade.model;

import java.util.ArrayList;
import java.util.List;

public final class PlannerData {
    private final List<Course> courses = new ArrayList<>();
    private final List<Assessment> assessments = new ArrayList<>();
    private final List<GradeScenario> scenarios = new ArrayList<>();
    public List<Course> courses() { return courses; }
    public List<Assessment> assessments() { return assessments; }
    public List<GradeScenario> scenarios() { return scenarios; }
}
