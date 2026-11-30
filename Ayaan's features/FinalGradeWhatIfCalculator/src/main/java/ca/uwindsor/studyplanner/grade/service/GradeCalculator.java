package ca.uwindsor.studyplanner.grade.service;

import ca.uwindsor.studyplanner.grade.model.Assessment;
import java.util.List;
import java.util.Map;

/** Pure calculations: actual grades are never overwritten by what-if predictions. */
public final class GradeCalculator {
    private static final double EPS = 1e-7;
    private GradeCalculator() {}

    public record CurrentGrade(double totalWeight, double gradedWeight, double weightedPoints,
                               Double averageOnGradedWork) {
        public boolean completeWeights() { return Math.abs(totalWeight - 100) < EPS; }
    }
    public record Projection(CurrentGrade current, double knownPoints, double unknownWeight,
                             double minimumPossible, double maximumPossible, Double finalGrade) {}
    public enum RequirementStatus { POSSIBLE, ALREADY_MET, IMPOSSIBLE, INCOMPLETE_WEIGHTS,
        OTHER_GRADES_MISSING, NOT_AVAILABLE, ZERO_WEIGHT }
    public record Requirement(RequirementStatus status, Double requiredPercent) {}

    public static CurrentGrade current(List<Assessment> assessments) {
        double weight = 0, gradedWeight = 0, points = 0;
        for (Assessment a : assessments) {
            weight += a.weight();
            if (a.graded()) {
                gradedWeight += a.weight();
                points += a.weight() * a.actualGrade() / 100.0;
            }
        }
        return new CurrentGrade(weight, gradedWeight, points,
                gradedWeight > EPS ? points / gradedWeight * 100.0 : null);
    }
    public static Projection project(List<Assessment> assessments, Map<String, Double> predictions) {
        CurrentGrade current = current(assessments);
        double known = 0, unknown = 0;
        for (Assessment a : assessments) {
            Double grade = a.graded() ? a.actualGrade() : predictions.get(a.id());
            if (grade == null) unknown += a.weight();
            else {
                Assessment.validatePercent(grade, "What-if grade");
                known += a.weight() * grade / 100.0;
            }
        }
        Double finalGrade = current.completeWeights() && unknown < EPS ? known : null;
        return new Projection(current, known, unknown, known, known + unknown, finalGrade);
    }
    /** To solve one missing assessment, other ungraded nonzero-weight assessments need predictions. */
    public static Requirement required(List<Assessment> assessments, Map<String, Double> predictions,
                                       String solveForId, double target) {
        Assessment.validatePercent(target, "Target grade");
        if (!current(assessments).completeWeights())
            return new Requirement(RequirementStatus.INCOMPLETE_WEIGHTS, null);
        Assessment selected = null;
        for (Assessment a : assessments) if (a.id().equals(solveForId)) selected = a;
        if (selected == null || selected.graded())
            return new Requirement(RequirementStatus.NOT_AVAILABLE, null);
        if (selected.weight() < EPS) return new Requirement(RequirementStatus.ZERO_WEIGHT, null);
        double known = 0;
        for (Assessment a : assessments) {
            if (a.id().equals(solveForId)) continue;
            Double grade = a.graded() ? a.actualGrade() : predictions.get(a.id());
            if (grade == null) {
                if (a.weight() > EPS) return new Requirement(RequirementStatus.OTHER_GRADES_MISSING, null);
            } else {
                Assessment.validatePercent(grade, "What-if grade");
                known += a.weight() * grade / 100.0;
            }
        }
        double needed = (target - known) * 100.0 / selected.weight();
        if (needed <= EPS) return new Requirement(RequirementStatus.ALREADY_MET, 0.0);
        if (needed > 100 + EPS) return new Requirement(RequirementStatus.IMPOSSIBLE, needed);
        return new Requirement(RequirementStatus.POSSIBLE, Math.min(100, needed));
    }
}
