package ca.uwindsor.studyplanner.group.service;

import ca.uwindsor.studyplanner.group.model.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Compares recurring availability, existing bookings and the actual clock. No Swing dependencies. */
public final class TimeFinderService {
    private TimeFinderService() {}
    private record Window(LocalTime start, LocalTime end) {}

    public static List<TimeOption> find(PlannerData data, String groupId, LocalDate from, LocalDate to,
                                        int minutes, LocalDateTime now, int maxResults) {
        StudyGroup group = requireGroup(data, groupId);
        validateSearch(group, from, to, minutes, now);
        if (maxResults <= 0) throw new IllegalArgumentException("Result limit must be positive.");
        List<TimeOption> options = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to) && options.size() < maxResults; date = date.plusDays(1)) {
            List<Window> common = commonWindows(data, group, date, null);
            for (Window window : common) {
                LocalTime first = window.start;
                if (date.equals(now.toLocalDate())) {
                    LocalTime cutoff = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES);
                    if (cutoff.isBefore(LocalTime.MAX.minusMinutes(1))) cutoff = cutoff.plusMinutes(1);
                    else continue;
                    if (cutoff.isAfter(first)) first = cutoff;
                }
                // Start with the beginning of the common window; also offer 15-minute increments.
                LocalTime cursor = first;
                while (!cursor.plusMinutes(minutes).isAfter(window.end) &&
                        cursor.plusMinutes(minutes).isAfter(cursor) && options.size() < maxResults) {
                    options.add(new TimeOption(date, cursor, cursor.plusMinutes(minutes), group.memberIds().size()));
                    cursor = cursor.plusMinutes(15);
                }
            }
        }
        return List.copyOf(options);
    }

    public static boolean isFree(PlannerData data, String groupId, LocalDate date,
                                 LocalTime start, int minutes, LocalDateTime now, String exceptSessionId) {
        if (date == null || start == null || minutes < 15 || minutes > 480) return false;
        LocalDateTime begins = LocalDateTime.of(date, start);
        if (begins.isBefore(now) || !start.plusMinutes(minutes).isAfter(start)) return false;
        StudyGroup group = requireGroup(data, groupId);
        return isFreeForMembers(data, group.memberIds(), date, start, minutes, now, exceptSessionId);
    }
    /** Used to edit a meeting without silently changing its original attendee list. */
    public static boolean isFreeForMembers(PlannerData data, List<String> memberIds, LocalDate date,
                                           LocalTime start, int minutes, LocalDateTime now, String exceptSessionId) {
        if (date == null || start == null || now == null || minutes < 15 || minutes > 480) return false;
        if (LocalDateTime.of(date,start).isBefore(now) || !start.plusMinutes(minutes).isAfter(start)) return false;
        if (memberIds.size() < 2) return false;
        LocalTime end = start.plusMinutes(minutes);
        StudyGroup group = new StudyGroup("check", "Meeting", "General", memberIds);
        for (Window w : commonWindows(data, group, date, exceptSessionId)) {
            if (!start.isBefore(w.start) && !end.isAfter(w.end)) return true;
        }
        return false;
    }

    private static void validateSearch(StudyGroup group, LocalDate from, LocalDate to,
                                       int minutes, LocalDateTime now) {
        if (group.memberIds().size() < 2) throw new IllegalArgumentException("Add at least two people to the group.");
        if (from == null || to == null || now == null || to.isBefore(from))
            throw new IllegalArgumentException("Choose a valid start and end date.");
        if (ChronoUnit.DAYS.between(from,to) > 30)
            throw new IllegalArgumentException("Search up to 31 days at a time.");
        if (minutes < 15 || minutes > 480)
            throw new IllegalArgumentException("Duration must be between 15 and 480 minutes.");
    }
    public static StudyGroup requireGroup(PlannerData data, String id) {
        return data.groups().stream().filter(g -> g.id().equals(id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Study group was not found."));
    }

    private static List<Window> commonWindows(PlannerData data, StudyGroup group, LocalDate date, String exceptSessionId) {
        List<Window> result = null;
        for (String memberId : group.memberIds()) {
            List<Window> free = new ArrayList<>();
            for (AvailabilitySlot a : data.availability())
                if (a.memberId().equals(memberId) && a.day() == date.getDayOfWeek())
                    free.add(new Window(a.start(), a.end()));
            free = merge(free);
            for (GroupSession s : data.sessions()) {
                if (s.status() != SessionStatus.PLANNED || !s.date().equals(date) ||
                    s.id().equals(exceptSessionId) || !s.memberIds().contains(memberId)) continue;
                free = subtract(free, new Window(s.start(), s.end()));
            }
            result = result == null ? free : intersect(result, free);
            if (result.isEmpty()) break;
        }
        return result == null ? List.of() : result;
    }
    private static List<Window> merge(List<Window> windows) {
        if (windows.isEmpty()) return List.of();
        List<Window> sorted = new ArrayList<>(windows);
        sorted.sort(Comparator.comparing(Window::start));
        List<Window> result = new ArrayList<>();
        Window last = sorted.get(0);
        for (int i=1;i<sorted.size();i++) {
            Window next = sorted.get(i);
            if (!next.start.isAfter(last.end)) last = new Window(last.start, max(last.end,next.end));
            else { result.add(last); last=next; }
        }
        result.add(last); return result;
    }
    private static List<Window> intersect(List<Window> a,List<Window> b) {
        List<Window> result=new ArrayList<>();
        for(Window x:a) for(Window y:b) {
            LocalTime start=max(x.start,y.start), end=min(x.end,y.end);
            if(start.isBefore(end)) result.add(new Window(start,end));
        }
        return merge(result);
    }
    private static List<Window> subtract(List<Window> free, Window busy) {
        List<Window> result=new ArrayList<>();
        for(Window w:free) {
            if (!busy.end.isAfter(w.start) || !busy.start.isBefore(w.end)) { result.add(w); continue; }
            if(w.start.isBefore(busy.start)) result.add(new Window(w.start,busy.start));
            if(busy.end.isBefore(w.end)) result.add(new Window(busy.end,w.end));
        }
        return result;
    }
    private static LocalTime min(LocalTime a,LocalTime b){return a.isBefore(b)?a:b;}
    private static LocalTime max(LocalTime a,LocalTime b){return a.isAfter(b)?a:b;}
}
