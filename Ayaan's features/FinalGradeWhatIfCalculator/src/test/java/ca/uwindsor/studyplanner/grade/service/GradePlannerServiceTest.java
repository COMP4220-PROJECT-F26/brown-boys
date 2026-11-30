package ca.uwindsor.studyplanner.grade.service;

import ca.uwindsor.studyplanner.grade.model.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class GradePlannerServiceTest {
    @Test public void addEditDeleteCourse() {
        GradePlannerService s=new GradePlannerService(new PlannerData());
        Course c=s.addCourse("  ELEC 2141  ");assertEquals("ELEC 2141",c.name());
        s.renameCourse(c.id(),"Circuits");assertEquals("Circuits",s.data().courses().get(0).name());
        s.deleteCourse(c.id());assertTrue(s.data().courses().isEmpty());
    }
    @Test public void rejectWeightOver100WithoutMutation() {
        GradePlannerService s=new GradePlannerService(new PlannerData());Course c=s.addCourse("Test");
        s.addAssessment(c.id(),"A","Assignments",80,75.);
        try{s.addAssessment(c.id(),"B","Final",25,null);fail();}catch(IllegalArgumentException expected){}
        assertEquals(1,s.data().assessments().size());
    }
    @Test public void editingWeightEnforcesTotal() {
        GradePlannerService s=new GradePlannerService(new PlannerData());Course c=s.addCourse("Test");
        Assessment a=s.addAssessment(c.id(),"A","Assignments",80,75.);
        s.addAssessment(c.id(),"B","Final",20,null);
        try{s.updateAssessment(a.id(),"A","Assignments",90,75.);fail();}catch(IllegalArgumentException expected){}
        assertEquals(80,s.assessmentsFor(c.id()).get(0).weight(),0.0001);
    }
    @Test public void scenarioDoesNotChangeActualGrades() {
        GradePlannerService s=new GradePlannerService(new PlannerData());Course c=s.addCourse("Test");
        Assessment actual=s.addAssessment(c.id(),"A","Assignments",40,70.);
        Assessment pending=s.addAssessment(c.id(),"B","Final",60,null);
        GradeScenario g=s.saveScenario(c.id(),"Expected",75,Map.of(actual.id(),0.,pending.id(),80.));
        assertFalse(g.predictions().containsKey(actual.id()));
        assertEquals(80,g.predictions().get(pending.id()),0.001);
        assertEquals(70,s.assessmentsFor(c.id()).get(0).actualGrade(),0.001);
    }
    @Test public void deletingAssessmentRemovesStaleScenarioKeys() {
        GradePlannerService s=new GradePlannerService(new PlannerData());Course c=s.addCourse("Test");
        Assessment a=s.addAssessment(c.id(),"A","Assignments",100,null);
        s.saveScenario(c.id(),"Expected",80,Map.of(a.id(),85.));
        s.deleteAssessment(a.id());
        assertTrue(s.scenariosFor(c.id()).get(0).predictions().isEmpty());
    }
    @Test public void removingCourseCascades() {
        GradePlannerService s=new GradePlannerService(new PlannerData());Course c=s.addCourse("Test");
        Assessment a=s.addAssessment(c.id(),"Final","Exam",100,null);
        s.saveScenario(c.id(),"Expected",80,Map.of(a.id(),75.));
        s.deleteCourse(c.id());
        assertTrue(s.data().courses().isEmpty());assertTrue(s.data().assessments().isEmpty());
        assertTrue(s.data().scenarios().isEmpty());
    }
    @Test public void scenarioMapIsImmutableCopy() {
        GradePlannerService s=new GradePlannerService(new PlannerData());Course c=s.addCourse("Test");
        Assessment a=s.addAssessment(c.id(),"Final","Exam",100,null);
        Map<String,Double> supplied=new HashMap<>(Map.of(a.id(),80.));
        GradeScenario g=s.saveScenario(c.id(),"Expected",75,supplied);
        supplied.put(a.id(),20.);assertEquals(80,g.predictions().get(a.id()),0.0001);
        try {g.predictions().put(a.id(),30.);fail();}catch(UnsupportedOperationException expected){}
    }
}
