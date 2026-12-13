package ca.uwindsor.studyplanner.grade.service;

import ca.uwindsor.studyplanner.grade.model.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

public final class GradePlannerService {
    private static final double EPS = 1e-7;
    private final PlannerData data;
    private final java.time.Clock clock;
    public GradePlannerService(PlannerData data) { this(data, java.time.Clock.systemDefaultZone()); }
    public GradePlannerService(PlannerData data, java.time.Clock clock) { this.data = Objects.requireNonNull(data); this.clock = Objects.requireNonNull(clock); }
    public PlannerData data() { return data; }
    public List<Assessment> assessmentsFor(String courseId) {
        return data.assessments().stream().filter(a -> a.courseId().equals(courseId)).collect(Collectors.toList());
    }
    public List<GradeScenario> scenariosFor(String courseId) {
        return data.scenarios().stream().filter(s -> s.courseId().equals(courseId)).collect(Collectors.toList());
    }
    public Course addCourse(String name) {
        Course course = new Course(UUID.randomUUID().toString(), name);
        data.courses().add(course); return course;
    }
    public void renameCourse(String id, String name) {
        int index = courseIndex(id);
        data.courses().set(index, new Course(id, name));
    }
    public void deleteCourse(String id) {
        data.courses().remove(courseIndex(id));
        data.assessments().removeIf(a -> a.courseId().equals(id));
        data.scenarios().removeIf(s -> s.courseId().equals(id));
    }
    public Assessment addAssessment(String courseId, String name, String category, double weight, Double actualGrade) {
        courseIndex(courseId);
        Assessment assessment = new Assessment(UUID.randomUUID().toString(),courseId,name,category,weight,actualGrade);
        validateTotal(courseId, assessment.weight(), null);
        data.assessments().add(assessment);
        return assessment;
    }
    public void updateAssessment(String id, String name, String category, double weight, Double actualGrade) {
        int index = assessmentIndex(id);
        Assessment original = data.assessments().get(index);
        Assessment next = new Assessment(id, original.courseId(), name, category, weight, actualGrade);
        validateTotal(original.courseId(), weight, id);
        data.assessments().set(index, next);
    }
    public void deleteAssessment(String id) {
        int index = assessmentIndex(id);
        Assessment original = data.assessments().remove(index);
        for (int i=0; i<data.scenarios().size(); i++) {
            GradeScenario old = data.scenarios().get(i);
            if (!old.courseId().equals(original.courseId()) || !old.predictions().containsKey(id)) continue;
            Map<String,Double> remaining = new LinkedHashMap<>(old.predictions());
            remaining.remove(id);
            data.scenarios().set(i, new GradeScenario(old.id(),old.courseId(),old.name(),old.targetGrade(),old.createdAt(),remaining));
        }
    }
    public GradeScenario saveScenario(String courseId, String name, double target, Map<String,Double> predictions) {
        courseIndex(courseId);
        Set<String> pendingIds = assessmentsFor(courseId).stream().filter(a -> !a.graded())
            .map(Assessment::id).collect(Collectors.toSet());
        Map<String,Double> valid = new LinkedHashMap<>();
        predictions.forEach((id, grade) -> { if (pendingIds.contains(id)) valid.put(id, grade); });
        GradeScenario scenario = new GradeScenario(UUID.randomUUID().toString(),courseId,name,target,LocalDateTime.now(clock),valid);
        data.scenarios().add(scenario); return scenario;
    }
    public void deleteScenario(String id) {
        if (!data.scenarios().removeIf(s -> s.id().equals(id)))
            throw new IllegalArgumentException("Scenario not found.");
    }
    private void validateTotal(String courseId, double newWeight, String omitId) {
        double sum = newWeight;
        for (Assessment a : assessmentsFor(courseId)) if (!a.id().equals(omitId)) sum += a.weight();
        if (sum > 100 + EPS) throw new IllegalArgumentException(
            String.format(java.util.Locale.US,"Weights would total %.2f%%. The limit is 100%%.",sum));
    }
    private int courseIndex(String id) {
        for (int i=0;i<data.courses().size();i++) if(data.courses().get(i).id().equals(id)) return i;
        throw new IllegalArgumentException("Course not found.");
    }
    private int assessmentIndex(String id) {
        for (int i=0;i<data.assessments().size();i++) if(data.assessments().get(i).id().equals(id)) return i;
        throw new IllegalArgumentException("Assessment not found.");
    }
}
