package ca.uwindsor.studyplanner.group;
import ca.uwindsor.studyplanner.group.model.*;
import ca.uwindsor.studyplanner.group.service.*;
import java.time.*;
final class TestFixtures {
    static final LocalDate MON = LocalDate.of(2026,11,30);
    static final LocalDateTime NOW=LocalDateTime.of(2026,11,29,12,0);
    static PlannerData sample() {
        PlannerData d=GroupStudyService.addGroup(PlannerData.empty(),"ELEC Study","ELEC 2141");
        String id=d.groups().get(0).id();
        for(String m:new String[]{"Ayaan","Ammar","Sara"})d=GroupStudyService.addMember(d,id,m);
        StudyGroup g=d.groups().get(0);
        d=GroupStudyService.addAvailability(d,g.memberIds().get(0),DayOfWeek.MONDAY,LocalTime.of(17,0),LocalTime.of(19,0));
        d=GroupStudyService.addAvailability(d,g.memberIds().get(1),DayOfWeek.MONDAY,LocalTime.of(18,0),LocalTime.of(20,0));
        d=GroupStudyService.addAvailability(d,g.memberIds().get(2),DayOfWeek.MONDAY,LocalTime.of(18,30),LocalTime.of(20,0));
        d=GroupStudyService.addAvailability(d,g.memberIds().get(0),DayOfWeek.TUESDAY,LocalTime.of(18,0),LocalTime.of(20,0));
        d=GroupStudyService.addAvailability(d,g.memberIds().get(1),DayOfWeek.TUESDAY,LocalTime.of(19,0),LocalTime.of(21,0));
        d=GroupStudyService.addAvailability(d,g.memberIds().get(2),DayOfWeek.TUESDAY,LocalTime.of(19,0),LocalTime.of(20,0));
        return d;
    }
}
