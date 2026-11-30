package ca.uwindsor.studyplanner.group;
import ca.uwindsor.studyplanner.group.model.*;
import ca.uwindsor.studyplanner.group.service.*;
import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;
public class GroupStudyServiceTest {
    @Test public void schedulingStoresAttendees() {
        PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();d=GroupStudyService.schedule(d,gid,"Exam prep",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);
        assertEquals(3,d.sessions().get(0).memberIds().size());
    }
    @Test public void cancelKeepsHistoryAndFreesTime() {
        PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();d=GroupStudyService.schedule(d,gid,"Review",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);
        d=GroupStudyService.cancelSession(d,d.sessions().get(0).id());
        assertEquals(SessionStatus.CANCELLED,d.sessions().get(0).status());
        assertEquals(1,TimeFinderService.find(d,gid,TestFixtures.MON.plusDays(1),TestFixtures.MON.plusDays(1),60,TestFixtures.NOW,80).size());
    }
    @Test public void memberNamesAreSharedAcrossGroups() {
        PlannerData d=TestFixtures.sample();d=GroupStudyService.addGroup(d,"Another","COMP");
        d=GroupStudyService.addMember(d,d.groups().get(1).id(),"ayaan");
        assertEquals(3,d.members().size());
        assertEquals(d.groups().get(0).memberIds().get(0),d.groups().get(1).memberIds().get(0));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsDuplicateMember(){PlannerData d=TestFixtures.sample();GroupStudyService.addMember(d,d.groups().get(0).id(),"Ayaan");}
    @Test(expected=IllegalArgumentException.class) public void rejectsDuplicateAvailability(){PlannerData d=TestFixtures.sample();GroupStudyService.addAvailability(d,d.groups().get(0).memberIds().get(0),DayOfWeek.MONDAY,LocalTime.of(17,0),LocalTime.of(19,0));}
    @Test(expected=IllegalArgumentException.class) public void rejectsUnscheduledSlot(){PlannerData d=TestFixtures.sample();GroupStudyService.schedule(d,d.groups().get(0).id(),"Review",TestFixtures.MON,LocalTime.of(17,0),60,TestFixtures.NOW);}
    @Test public void editSessionExcludesItselfFromConflictCheck(){PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();d=GroupStudyService.schedule(d,gid,"Review",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);String id=d.sessions().get(0).id();d=GroupStudyService.editSession(d,id,"New topic",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);assertEquals("New topic",d.sessions().get(0).topic());}
    @Test public void removingGroupDoesNotEraseSharedMember(){PlannerData d=TestFixtures.sample();d=GroupStudyService.removeGroup(d,d.groups().get(0).id());assertEquals(0,d.groups().size());assertEquals(3,d.members().size());}
    @Test public void removingSlotDoesNotDeleteMeetings(){PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();d=GroupStudyService.schedule(d,gid,"Review",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);d=GroupStudyService.removeAvailability(d,d.availability().get(0).id());assertEquals(1,d.sessions().size());}
}
