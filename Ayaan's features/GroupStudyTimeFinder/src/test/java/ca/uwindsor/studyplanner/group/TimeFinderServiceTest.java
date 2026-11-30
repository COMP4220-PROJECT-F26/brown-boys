package ca.uwindsor.studyplanner.group;
import ca.uwindsor.studyplanner.group.model.*;
import ca.uwindsor.studyplanner.group.service.*;
import org.junit.Test;
import java.time.*;
import java.util.*;
import static org.junit.Assert.*;

public class TimeFinderServiceTest {
    @Test public void findsOneHourOnTuesdayNotMonday() {
        PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();
        List<TimeOption> options=TimeFinderService.find(d,gid,TestFixtures.MON,TestFixtures.MON.plusDays(1),60,TestFixtures.NOW,80);
        assertEquals(1,options.size());assertEquals(TestFixtures.MON.plusDays(1),options.get(0).date());
        assertEquals(LocalTime.of(19,0),options.get(0).start());
    }
    @Test public void thirtyMinuteMondayOverlapIsFound() {
        PlannerData d=TestFixtures.sample();List<TimeOption> times=TimeFinderService.find(d,d.groups().get(0).id(),TestFixtures.MON,TestFixtures.MON,30,TestFixtures.NOW,80);
        assertEquals(1,times.size());assertEquals(LocalTime.of(18,30),times.get(0).start());
    }
    @Test public void bookingRemovesAlreadyBookedTime() {
        PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();
        d=GroupStudyService.schedule(d,gid,"Practice",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);
        assertTrue(TimeFinderService.find(d,gid,TestFixtures.MON,TestFixtures.MON.plusDays(1),60,TestFixtures.NOW,80).isEmpty());
    }
    @Test public void pastTimesAreNotOffered() {
        PlannerData d=TestFixtures.sample();String gid=d.groups().get(0).id();
        assertTrue(TimeFinderService.find(d,gid,TestFixtures.MON,TestFixtures.MON,30,LocalDateTime.of(2026,11,30,19,30),80).isEmpty());
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsTooLongDateRange(){PlannerData d=TestFixtures.sample();TimeFinderService.find(d,d.groups().get(0).id(),TestFixtures.MON,TestFixtures.MON.plusDays(40),30,TestFixtures.NOW,80);}
    @Test(expected=IllegalArgumentException.class) public void requiresTwoMembers(){PlannerData d=GroupStudyService.addGroup(PlannerData.empty(),"Solo","COMP");TimeFinderService.find(d,d.groups().get(0).id(),TestFixtures.MON,TestFixtures.MON,30,TestFixtures.NOW,80);}
    @Test public void bookedMemberBlocksDifferentGroup() {
        PlannerData d=TestFixtures.sample();String first=d.groups().get(0).id();
        d=GroupStudyService.addGroup(d,"Second Study","Math");String second=d.groups().get(1).id();
        d=GroupStudyService.addMember(d,second,"Ayaan");d=GroupStudyService.addMember(d,second,"Ammar");
        d=GroupStudyService.schedule(d,first,"Practice",TestFixtures.MON.plusDays(1),LocalTime.of(19,0),60,TestFixtures.NOW);
        assertTrue(TimeFinderService.find(d,second,TestFixtures.MON.plusDays(1),TestFixtures.MON.plusDays(1),60,TestFixtures.NOW,80).isEmpty());
    }
}
