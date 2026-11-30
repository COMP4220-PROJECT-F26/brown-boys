package ca.uwindsor.studyplanner.grade.storage;

import ca.uwindsor.studyplanner.grade.model.*;
import ca.uwindsor.studyplanner.grade.service.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class LocalStorageTest {
    @Test public void saveAndReloadWithUnicodeAndTabs() throws Exception {
        Path dir=Files.createTempDirectory("grade with spaces ");LocalStorage store=new LocalStorage(dir);
        GradePlannerService s=new GradePlannerService(new PlannerData());
        Course c=s.addCourse("Math\tÉtude");
        Assessment a=s.addAssessment(c.id(),"Lab\nOne","Labs",25,0.);
        Assessment b=s.addAssessment(c.id(),"Final","Final Exam",75,null);
        s.saveScenario(c.id(),"Best\ncase",80,Map.of(b.id(),90.));
        store.save(s.data());PlannerData loaded=store.load();
        assertEquals("Math\tÉtude",loaded.courses().get(0).name());
        assertEquals("Lab\nOne",loaded.assessments().get(0).name());
        assertEquals(0,loaded.assessments().get(0).actualGrade(),0.01);
        assertNull(loaded.assessments().get(1).actualGrade());
        assertEquals(90,loaded.scenarios().get(0).predictions().get(b.id()),0.01);
    }
    @Test public void backupsAreReadableAndOriginalRemainsUnchanged() throws Exception {
        Path dir=Files.createTempDirectory("grade-backup");LocalStorage store=new LocalStorage(dir);
        GradePlannerService s=new GradePlannerService(new PlannerData());
        s.addCourse("Before deletion");store.save(s.data());
        byte[] original=Files.readAllBytes(store.file());
        Path backup=store.backup();assertNotNull(backup);assertArrayEquals(original,Files.readAllBytes(backup));
        s.data().courses().clear();store.save(s.data());
        Files.copy(backup,store.file(),StandardCopyOption.REPLACE_EXISTING);
        assertEquals("Before deletion",store.load().courses().get(0).name());
    }
    @Test public void missingSaveStartsEmpty() throws Exception {
        LocalStorage store=new LocalStorage(Files.createTempDirectory("empty-grade"));
        assertTrue(store.load().courses().isEmpty()); assertNull(store.backup());
    }
    @Test public void damagedSaveFailsWithoutOverwriting() throws Exception {
        Path dir=Files.createTempDirectory("damaged-grade");LocalStorage store=new LocalStorage(dir);
        Files.writeString(store.file(),"BAD FILE");
        try {store.load();fail();}catch(java.io.IOException expected){}
        assertEquals("BAD FILE",Files.readString(store.file()));
    }
}
