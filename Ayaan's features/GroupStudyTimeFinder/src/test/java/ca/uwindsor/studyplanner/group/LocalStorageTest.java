package ca.uwindsor.studyplanner.group;
import ca.uwindsor.studyplanner.group.model.*;
import ca.uwindsor.studyplanner.group.storage.*;
import ca.uwindsor.studyplanner.group.service.*;
import org.junit.Test;
import java.nio.file.*;
import java.time.*;
import static org.junit.Assert.*;
public class LocalStorageTest {
    @Test public void savesAndReloadsData() throws Exception {
        Path folder=Files.createTempDirectory("group-study-test-");LocalStorage storage=new LocalStorage(folder.resolve("plan.tsv"));
        PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();d=GroupStudyService.schedule(d,gid,"Circuits, RC & RL",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);
        storage.save(d);PlannerData loaded=storage.load();
        assertEquals(3,loaded.members().size());assertEquals(6,loaded.availability().size());assertEquals("Circuits, RC & RL",loaded.sessions().get(0).topic());
        assertEquals(d.sessions().get(0).memberIds(),loaded.sessions().get(0).memberIds());
    }
    @Test public void makesBackupBeforeRemoval() throws Exception {
        Path folder=Files.createTempDirectory("group-study-test-");LocalStorage storage=new LocalStorage(folder.resolve("plan.tsv"));
        PlannerData d=TestFixtures.sample();storage.save(d);Path backup=storage.backup();
        storage.save(GroupStudyService.removeGroup(d,d.groups().get(0).id()));
        assertTrue(Files.exists(backup));
        assertEquals(1,new LocalStorage(backup).load().groups().size());
    }
    @Test(expected=java.io.IOException.class) public void corruptDataRaisesError() throws Exception {
        Path folder=Files.createTempDirectory("group-study-test-");Path file=folder.resolve("plan.tsv");
        Files.writeString(file,"invalid file");new LocalStorage(file).load();
    }
}
