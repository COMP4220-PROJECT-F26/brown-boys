package ca.uwindsor.studyplanner.grade.service;

import ca.uwindsor.studyplanner.grade.model.Assessment;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class GradeCalculatorTest {
    private static Assessment a(String id,double weight,Double score) {return new Assessment(id,"c",id,"Other",weight,score);}
    private static List<Assessment> sample() {return List.of(a("assign",20,85.),a("midterm",30,70.),a("final",50,null));}

    @Test public void weightedCurrentAverage() {
        var summary=GradeCalculator.current(sample());
        assertEquals(50,summary.gradedWeight(),0.00001);
        assertEquals(38,summary.weightedPoints(),0.00001);
        assertEquals(76,summary.averageOnGradedWork(),0.00001);
    }
    @Test public void projectedOverall78() {
        var p=GradeCalculator.project(sample(),Map.of("final",80.));
        assertEquals(78,p.finalGrade(),0.00001);
    }
    @Test public void missingGradeIsNotZero() {
        var p=GradeCalculator.project(sample(),Map.of());
        assertNull(p.finalGrade());
        assertEquals(38,p.minimumPossible(),0.00001);
        assertEquals(88,p.maximumPossible(),0.00001);
        assertEquals(50,p.unknownWeight(),0.00001);
    }
    @Test public void realZeroIsGraded() {
        var p=GradeCalculator.project(List.of(a("a",50,0.),a("b",50,80.)),Map.of());
        assertEquals(40,p.finalGrade(),0.00001);
        assertEquals(0,GradeCalculator.current(List.of(a("a",100,0.))).averageOnGradedWork(),0.0001);
    }
    @Test public void actualGradesAreNotOverridden() {
        var p=GradeCalculator.project(sample(),Map.of("assign",0.,"final",80.));
        assertEquals(78,p.finalGrade(),0.00001);
    }
    @Test public void requiredExamScore() {
        var req=GradeCalculator.required(sample(),Map.of(),"final",80);
        assertEquals(GradeCalculator.RequirementStatus.POSSIBLE,req.status());
        assertEquals(84,req.requiredPercent(),0.00001);
    }
    @Test public void impossibleTarget() {
        var req=GradeCalculator.required(sample(),Map.of(),"final",95);
        assertEquals(GradeCalculator.RequirementStatus.IMPOSSIBLE,req.status());
        assertEquals(114,req.requiredPercent(),0.00001);
    }
    @Test public void alreadyGuaranteed() {
        var req=GradeCalculator.required(List.of(a("done",90,100.),a("final",10,null)),Map.of(),"final",80);
        assertEquals(GradeCalculator.RequirementStatus.ALREADY_MET,req.status());
        assertEquals(0,req.requiredPercent(),0.00001);
    }
    @Test public void missingOtherPredictions() {
        var s=List.of(a("a",20,80.),a("quiz",30,null),a("final",50,null));
        assertEquals(GradeCalculator.RequirementStatus.OTHER_GRADES_MISSING,
            GradeCalculator.required(s,Map.of(),"final",75).status());
        assertEquals(GradeCalculator.RequirementStatus.POSSIBLE,
            GradeCalculator.required(s,Map.of("quiz",75.),"final",75).status());
    }
    @Test public void missingScheme() {
        var s=List.of(a("a",20,80.),a("final",50,null));
        assertFalse(GradeCalculator.current(s).completeWeights());
        assertNull(GradeCalculator.project(s,Map.of("final",90.)).finalGrade());
        assertEquals(GradeCalculator.RequirementStatus.INCOMPLETE_WEIGHTS,
            GradeCalculator.required(s,Map.of(),"final",75).status());
    }
    @Test public void zeroWeightCannotSolve() {
        var req=GradeCalculator.required(List.of(a("a",100,50.),a("zero",0,null)),Map.of(),"zero",75);
        assertEquals(GradeCalculator.RequirementStatus.ZERO_WEIGHT,req.status());
    }
    @Test public void gradedAssessmentCannotSolve() {
        var req=GradeCalculator.required(sample(),Map.of(),"assign",75);
        assertEquals(GradeCalculator.RequirementStatus.NOT_AVAILABLE,req.status());
    }
    @Test public void rejectInvalidGradesAndWeights() {
        for(double x:new double[]{-1,101,Double.NaN,Double.POSITIVE_INFINITY}) {
            try {new Assessment("x","c","a","a",x,null);fail("invalid weight "+x);}catch(IllegalArgumentException expected){}
            try {new Assessment("x","c","a","a",10,x);fail("invalid grade "+x);}catch(IllegalArgumentException expected){}
        }
    }
    @Test public void multipleAssignmentsAndFractionalWeights() {
        var s=List.of(a("a1",12.5,80.),a("a2",12.5,100.),a("mid",25,60.),a("final",50,80.));
        assertEquals(77.5,GradeCalculator.project(s,Map.of()).finalGrade(),0.00001);
    }
}
