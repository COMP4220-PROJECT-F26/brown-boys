package ca.uwindsor.studyplanner.rescue.service;

import ca.uwindsor.studyplanner.rescue.model.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** Pure Java backend: no Swing, files or network calls. Safe to call from another feature. */
public final class RescueEngine {
    private RescueEngine() {}

    /** Rebuild unfinished study time during a given Monday-Sunday week. */
    public static RescueResult rescue(List<WorkItem> goals, List<StudySession> original,
                                      Map<DayOfWeek, Availability> windows, LocalDate weekStart,
                                      LocalDateTime now, int chunkMinutes) {
        Objects.requireNonNull(goals, "goals");
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(windows, "windows");
        Objects.requireNonNull(weekStart, "weekStart");
        Objects.requireNonNull(now, "now");
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("Choose a Monday as the week start.");
        }
        if (chunkMinutes < 5 || chunkMinutes > 240 || chunkMinutes % 5 != 0) {
            throw new IllegalArgumentException("Session block size must be 5-240 minutes, in 5-minute steps.");
        }
        Map<String, WorkItem> byId = goals.stream().collect(Collectors.toMap(WorkItem::id, w -> w));
        if (byId.size() != goals.size()) throw new IllegalArgumentException("Duplicate goal ID.");
        Set<String> sessionIds = new HashSet<>();
        for (StudySession s : original) {
            if (!byId.containsKey(s.workId())) throw new IllegalArgumentException("Session has unknown goal ID.");
            if (!sessionIds.add(s.id())) throw new IllegalArgumentException("Duplicate session ID.");
        }
        LocalDate weekEnd = weekStart.plusDays(6);
        List<StudySession> kept = new ArrayList<>();
        int removed = 0;
        for (StudySession s : original) {
            boolean inside = !s.startsAt().toLocalDate().isBefore(weekStart)
                    && !s.startsAt().toLocalDate().isAfter(weekEnd);
            // Keep all history and anything outside this week. Unfinished plans inside the
            // target week are replaced rather than appended (important for idempotence).
            if (inside && s.status() == SessionStatus.PLANNED) removed++;
            else kept.add(s);
        }
        // Occupied slots include completed sessions in the week, even if belonging to other goals.
        List<StudySession> occupied = new ArrayList<>();
        for (StudySession s : kept) {
            if (s.status() == SessionStatus.COMPLETED || s.status() == SessionStatus.PLANNED) {
                occupied.add(s);
            }
        }
        // Earlier deadlines first; at the same deadline lower confidence is more urgent.
        List<WorkItem> order = new ArrayList<>(goals);
        order.sort(Comparator.comparing(WorkItem::examDate)
                .thenComparingInt(WorkItem::confidence)
                .thenComparing(WorkItem::course).thenComparing(WorkItem::topic)
                .thenComparing(WorkItem::id));
        // A missed block can never be "rescued" into its own original timeslot.
        // In actual use, the real clock already prevents this. For future-date demo
        // simulations (and legacy save files), also apply a cutoff PER GOAL at the
        // end of its latest missed session in the target week.
        Map<String, LocalDateTime> missedEndByGoal = new HashMap<>();
        for (StudySession session : kept) {
            LocalDate date = session.startsAt().toLocalDate();
            if (session.status().isMissed()
                    && !date.isBefore(weekStart) && !date.isAfter(weekEnd)) {
                missedEndByGoal.merge(session.workId(), session.endsAt(),
                        (earlier, later) -> earlier.isAfter(later) ? earlier : later);
            }
        }
        Map<String, Integer> remaining = new LinkedHashMap<>();
        List<StudySession> generated = new ArrayList<>();
        int scheduled = 0;
        for (WorkItem goal : order) {
            int completed = kept.stream().filter(s -> s.workId().equals(goal.id())
                    && s.status() == SessionStatus.COMPLETED).mapToInt(StudySession::minutes).sum();
            int protectedPlanned = kept.stream().filter(s -> s.workId().equals(goal.id())
                    && s.status() == SessionStatus.PLANNED && s.endsAt().isAfter(now))
                    .mapToInt(StudySession::minutes).sum();
            int due = Math.max(0, goal.targetMinutes() - completed - protectedPlanned);
            LocalDateTime earliestStart = now;
            LocalDateTime latestMissedEnd = missedEndByGoal.get(goal.id());
            if (latestMissedEnd != null && latestMissedEnd.isAfter(earliestStart)) {
                earliestStart = latestMissedEnd;
            }
            SchedulePlacement placement = place(goal, due, windows, weekStart, earliestStart,
                    chunkMinutes, occupied, "");
            generated.addAll(placement.generated());
            scheduled += placement.minutesScheduled();
            due = placement.minutesRemaining();
            remaining.put(goal.id(), due);
        }
        kept.addAll(generated);
        kept.sort(Comparator.comparing(StudySession::startsAt).thenComparing(StudySession::id));
        return new RescueResult(List.copyOf(kept), Collections.unmodifiableMap(remaining), scheduled, removed);
    }

    /**
     * Rescue only the chosen missed session. Other sessions—including other courses'
     * existing plans—are not rebuilt, moved or deleted. Re-running selected rescue
     * replaces only unfinished replacements linked to this missed session in this week.
     *
     * @param missedId ID of an existing MISSED or SIMULATED_MISSED session
     */
    public static RescueResult rescueSelected(List<WorkItem> goals, List<StudySession> original,
            Map<DayOfWeek, Availability> windows, LocalDate weekStart,
            LocalDateTime now, int chunkMinutes, String missedId) {
        Objects.requireNonNull(goals, "goals");
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(windows, "windows");
        Objects.requireNonNull(weekStart, "weekStart");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(missedId, "missedId");
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("Choose a Monday as the week start.");
        }
        if (chunkMinutes < 5 || chunkMinutes > 240 || chunkMinutes % 5 != 0) {
            throw new IllegalArgumentException("Session block size must be 5-240 minutes, in 5-minute steps.");
        }
        Map<String, WorkItem> byId = goals.stream().collect(Collectors.toMap(WorkItem::id, g -> g));
        if (byId.size() != goals.size()) throw new IllegalArgumentException("Duplicate goal ID.");
        Set<String> uniqueIds = new HashSet<>();
        StudySession missed = null;
        for (StudySession s : original) {
            if (!byId.containsKey(s.workId())) throw new IllegalArgumentException("Unknown goal for session.");
            if (!uniqueIds.add(s.id())) throw new IllegalArgumentException("Duplicate session ID.");
            if (s.id().equals(missedId)) missed = s;
        }
        if (missed == null || !missed.status().isMissed()) {
            throw new IllegalArgumentException("Select a MISSED or SIMULATED MISSED session first.");
        }
        WorkItem goal = byId.get(missed.workId());
        LocalDate weekEnd = weekStart.plusDays(6);
        if (missed.endsAt().toLocalDate().isAfter(weekEnd)) {
            throw new IllegalArgumentException("Choose a week on or after the missed session ends.");
        }
        // Keep completed linked replacements and any outside-week linked plans.
        // Only unfinished plans belonging to THIS missed session inside THIS week
        // can be rebuilt. This must never touch other courses or other missed sessions.
        List<StudySession> kept = new ArrayList<>();
        int removed = 0;
        for (StudySession s : original) {
            boolean inWeek = !s.startsAt().toLocalDate().isBefore(weekStart)
                    && !s.startsAt().toLocalDate().isAfter(weekEnd);
            if (inWeek && s.status() == SessionStatus.PLANNED
                    && s.sourceMissedSessionId().equals(missed.id())) removed++;
            else kept.add(s);
        }
        String selectedMissId = missed.id();
        int alreadyRescued = kept.stream().filter(s -> selectedMissId.equals(s.sourceMissedSessionId())
                && (s.status() == SessionStatus.COMPLETED || s.status() == SessionStatus.PLANNED))
                .mapToInt(StudySession::minutes).sum();
        int completed = kept.stream().filter(s -> s.workId().equals(goal.id())
                && s.status() == SessionStatus.COMPLETED).mapToInt(StudySession::minutes).sum();
        int planned = kept.stream().filter(s -> s.workId().equals(goal.id())
                && s.status() == SessionStatus.PLANNED).mapToInt(StudySession::minutes).sum();
        // Never book more than either the missed block or the goal's remaining budget.
        // Existing plans are protected and count toward the goal's total.
        int toRescue = Math.min(Math.max(0, missed.minutes() - alreadyRescued),
                Math.max(0, goal.targetMinutes() - completed - planned));
        List<StudySession> occupied = new ArrayList<>();
        for (StudySession s : kept) {
            if (s.status() == SessionStatus.COMPLETED || s.status() == SessionStatus.PLANNED) {
                occupied.add(s);
            }
        }
        LocalDateTime earliest = now.isAfter(missed.endsAt()) ? now : missed.endsAt();
        SchedulePlacement placement = place(goal, toRescue, windows, weekStart, earliest,
                chunkMinutes, occupied, missed.id());
        kept.addAll(placement.generated());
        kept.sort(Comparator.comparing(StudySession::startsAt).thenComparing(StudySession::id));
        return new RescueResult(List.copyOf(kept),
                Map.of(goal.id(), placement.minutesRemaining()), placement.minutesScheduled(), removed);
    }

    /** A single allocation routine shared by full-week and selected-session rescue. */
    private static SchedulePlacement place(WorkItem goal, int due,
            Map<DayOfWeek, Availability> windows, LocalDate weekStart,
            LocalDateTime earliestStart, int chunkMinutes,
            List<StudySession> occupied, String missedSourceId) {
        List<StudySession> generated = new ArrayList<>();
        int scheduled = 0;
        for (int i = 0; i < 7 && due > 0; i++) {
            LocalDate date = weekStart.plusDays(i);
            if (!date.isBefore(goal.examDate())) break;
            Availability availability = windows.get(date.getDayOfWeek());
            if (availability == null || !availability.enabled()) continue;
            LocalDateTime slot = LocalDateTime.of(date, availability.start());
            LocalDateTime end = LocalDateTime.of(date, availability.end());
            if (slot.isBefore(earliestStart)) slot = roundUpToFiveMinutes(earliestStart);
            while (slot.isBefore(end) && due > 0) {
                LocalDateTime blockedUntil = slot;
                for (StudySession existing : occupied) {
                    if (existing.startsAt().isBefore(slot.plusMinutes(1))
                            && existing.endsAt().isAfter(slot)
                            && existing.endsAt().isAfter(blockedUntil)) {
                        blockedUntil = existing.endsAt();
                    }
                }
                if (blockedUntil.isAfter(slot)) { slot = blockedUntil; continue; }
                LocalDateTime nextBusy = end;
                for (StudySession existing : occupied) {
                    if (existing.startsAt().isAfter(slot) && existing.startsAt().isBefore(nextBusy)) {
                        nextBusy = existing.startsAt();
                    }
                }
                long free = Duration.between(slot, nextBusy).toMinutes();
                int minutes = (int) Math.min(Math.min(free, (long) chunkMinutes), (long) due);
                if (minutes < 1) { slot = nextBusy.isAfter(slot) ? nextBusy : slot.plusMinutes(5); continue; }
                String identity = goal.id() + "|" + (missedSourceId.isEmpty() ? "" : missedSourceId + "|")
                        + slot + "|" + minutes;
                String deterministicId = UUID.nameUUIDFromBytes(
                        identity.getBytes(StandardCharsets.UTF_8)).toString();
                StudySession replacement = new StudySession(deterministicId, goal.id(), slot,
                        minutes, SessionStatus.PLANNED, true, missedSourceId);
                generated.add(replacement);
                occupied.add(replacement);
                due -= minutes;
                scheduled += minutes;
                slot = replacement.endsAt();
            }
        }
        return new SchedulePlacement(generated, scheduled, due);
    }

    private record SchedulePlacement(List<StudySession> generated,
                                     int minutesScheduled, int minutesRemaining) {}

    private static LocalDateTime roundUpToFiveMinutes(LocalDateTime value) {
        LocalDateTime truncated = value.withSecond(0).withNano(0);
        if (truncated.isBefore(value)) truncated = truncated.plusMinutes(1);
        int remainder = truncated.getMinute() % 5;
        if (remainder != 0) truncated = truncated.plusMinutes(5 - remainder);
        return truncated;
    }
}
