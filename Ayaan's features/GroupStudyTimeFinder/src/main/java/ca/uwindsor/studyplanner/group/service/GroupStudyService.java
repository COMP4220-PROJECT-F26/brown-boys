package ca.uwindsor.studyplanner.group.service;

import ca.uwindsor.studyplanner.group.model.*;
import java.time.*;
import java.util.*;

/** All editing actions return a new plan, so the GUI can save it only after validation. */
public final class GroupStudyService {
    private GroupStudyService() {}
    private static String id() { return UUID.randomUUID().toString(); }

    public static PlannerData addGroup(PlannerData data,String name,String course) {
        checkText(name,"Group name"); checkText(course,"Course");
        if(data.groups().stream().anyMatch(g -> g.name().equalsIgnoreCase(name.trim())))
            throw new IllegalArgumentException("A group with this name already exists.");
        List<StudyGroup> groups=new ArrayList<>(data.groups());
        groups.add(new StudyGroup(id(),name,course,List.of()));
        return new PlannerData(groups,data.members(),data.availability(),data.sessions());
    }
    public static PlannerData editGroup(PlannerData data,String groupId,String name,String course) {
        checkText(name,"Group name"); checkText(course,"Course");
        TimeFinderService.requireGroup(data,groupId);
        if(data.groups().stream().anyMatch(g -> !g.id().equals(groupId) && g.name().equalsIgnoreCase(name.trim())))
            throw new IllegalArgumentException("A group with this name already exists.");
        List<StudyGroup> groups=new ArrayList<>();
        for(StudyGroup g:data.groups()) groups.add(g.id().equals(groupId)?new StudyGroup(groupId,name,course,g.memberIds()):g);
        return new PlannerData(groups,data.members(),data.availability(),data.sessions());
    }
    public static PlannerData removeGroup(PlannerData data,String groupId) {
        TimeFinderService.requireGroup(data,groupId);
        // Shared members/availability stay available for other groups.
        return new PlannerData(data.groups().stream().filter(g->!g.id().equals(groupId)).toList(),
            data.members(), data.availability(),data.sessions().stream().filter(s->!s.groupId().equals(groupId)).toList());
    }
    public static PlannerData addMember(PlannerData data,String groupId,String name) {
        checkText(name,"Student name");
        StudyGroup group=TimeFinderService.requireGroup(data,groupId);
        Member member=data.members().stream().filter(m->m.name().equalsIgnoreCase(name.trim())).findFirst().orElse(null);
        List<Member> members=new ArrayList<>(data.members());
        if(member==null) { member=new Member(id(),name); members.add(member); }
        if(group.memberIds().contains(member.id())) throw new IllegalArgumentException("This student is already in the group.");
        List<String> ids=new ArrayList<>(group.memberIds()); ids.add(member.id());
        return new PlannerData(replaceGroup(data.groups(),group.withMembers(ids)),members,data.availability(),data.sessions());
    }
    public static PlannerData removeMember(PlannerData data,String groupId,String memberId) {
        StudyGroup group=TimeFinderService.requireGroup(data,groupId);
        if(!group.memberIds().contains(memberId)) throw new IllegalArgumentException("Student is not in the group.");
        return new PlannerData(replaceGroup(data.groups(),group.withMembers(group.memberIds().stream().filter(i->!i.equals(memberId)).toList())),
            data.members(),data.availability(),data.sessions());
    }
    private static List<StudyGroup> replaceGroup(List<StudyGroup> groups,StudyGroup updated) {
        return groups.stream().map(g->g.id().equals(updated.id())?updated:g).toList();
    }
    public static PlannerData addAvailability(PlannerData data,String memberId,DayOfWeek day,LocalTime start,LocalTime end) {
        if(data.members().stream().noneMatch(m->m.id().equals(memberId))) throw new IllegalArgumentException("Choose a valid student.");
        if(data.availability().stream().anyMatch(a->a.memberId().equals(memberId) && a.day()==day && a.start().equals(start) && a.end().equals(end)))
            throw new IllegalArgumentException("This exact availability is already entered.");
        List<AvailabilitySlot> slots=new ArrayList<>(data.availability());
        slots.add(new AvailabilitySlot(id(),memberId,day,start,end));
        return new PlannerData(data.groups(),data.members(),slots,data.sessions());
    }
    public static PlannerData removeAvailability(PlannerData data,String slotId) {
        if(data.availability().stream().noneMatch(a->a.id().equals(slotId))) throw new IllegalArgumentException("Select an availability entry.");
        return new PlannerData(data.groups(),data.members(),data.availability().stream().filter(a->!a.id().equals(slotId)).toList(),data.sessions());
    }
    public static PlannerData schedule(PlannerData data,String groupId,String topic,LocalDate date,LocalTime start,int minutes,LocalDateTime now) {
        checkText(topic,"Session topic");
        if(!TimeFinderService.isFree(data,groupId,date,start,minutes,now,null))
            throw new IllegalArgumentException("This time is unavailable for one or more members, or conflicts with a saved session.");
        StudyGroup group=TimeFinderService.requireGroup(data,groupId);
        List<GroupSession> sessions=new ArrayList<>(data.sessions());
        sessions.add(new GroupSession(id(),groupId,topic,date,start,minutes,group.memberIds(),SessionStatus.PLANNED));
        return new PlannerData(data.groups(),data.members(),data.availability(),sessions);
    }
    public static PlannerData editSession(PlannerData data,String sessionId,String topic,LocalDate date,LocalTime start,int minutes,LocalDateTime now) {
        checkText(topic,"Session topic");
        GroupSession original=requireSession(data,sessionId);
        if(original.status()!=SessionStatus.PLANNED) throw new IllegalArgumentException("Cancelled sessions cannot be edited.");
        if(!TimeFinderService.isFreeForMembers(data,original.memberIds(),date,start,minutes,now,sessionId))
            throw new IllegalArgumentException("The updated time conflicts with availability or an existing meeting.");
        GroupSession updated=new GroupSession(sessionId,original.groupId(),topic,date,start,minutes,original.memberIds(),original.status());
        return new PlannerData(data.groups(),data.members(),data.availability(),data.sessions().stream().map(s->s.id().equals(sessionId)?updated:s).toList());
    }
    public static PlannerData cancelSession(PlannerData data,String sessionId) {
        GroupSession session=requireSession(data,sessionId);
        if(session.status()==SessionStatus.CANCELLED) throw new IllegalArgumentException("This meeting is already cancelled.");
        return new PlannerData(data.groups(),data.members(),data.availability(),data.sessions().stream().map(s->s.id().equals(sessionId)?s.withStatus(SessionStatus.CANCELLED):s).toList());
    }
    public static PlannerData removeSession(PlannerData data,String sessionId) {
        requireSession(data,sessionId);
        return new PlannerData(data.groups(),data.members(),data.availability(),data.sessions().stream().filter(s->!s.id().equals(sessionId)).toList());
    }
    public static GroupSession requireSession(PlannerData data,String id) {
        return data.sessions().stream().filter(s->s.id().equals(id)).findFirst().orElseThrow(()->new IllegalArgumentException("Meeting not found."));
    }
    private static void checkText(String value,String field) {
        if(value==null || value.isBlank()) throw new IllegalArgumentException(field + " cannot be empty.");
        if(value.trim().length()>100) throw new IllegalArgumentException(field + " is too long (100 characters max).");
    }
}
