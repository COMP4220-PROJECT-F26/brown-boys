package com.studyplanner;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

public final class AvailabilitySection {
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.ENGLISH);
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private AvailabilitySection() {}

    public static String render(AvailabilityRepository repository, Clock clock,
                                String error, Map<String, String> fields) throws SQLException {
        return render(repository, clock, error, fields, Map.of(), Map.of());
    }

    public static String render(
            AvailabilityRepository repository, Clock clock, String error,
            Map<String, String> fields, Map<LocalDate, Long> completedByDay,
            Map<LocalDate, Long> plannedByDay) throws SQLException {

        var days = repository.findLimits();
        String selectedDate = fields.getOrDefault("date", "");
        boolean inlineError = !error.isEmpty() && "saveLimit".equals(fields.get("action"))
                && "1".equals(fields.get("existing"))
                && days.stream().anyMatch(d -> d.date().toString().equals(selectedDate));
        boolean windowError = !error.isEmpty() && !inlineError;
        String date = windowError ? selectedDate : LocalDate.now(clock).toString();

        var html = new StringBuilder("""
                <section class="step-panel" id="availability" data-step="3" aria-labelledby="time-heading">
                    <header class="step-heading"><p class="eyebrow">STEP 3 OF 4</p>
                        <h2 id="time-heading" tabindex="-1">When do you have time to study?</h2>
                        <p>Add a free window before your exam day. Start with one day; you can add more below.</p>
                    </header>
                    <div class="panel"><h3>Add a study window</h3>
                """);
        if (windowError) html.append(errorBox(error));
        html.append("""
                    <form action="/availability" method="post" class="window-form" data-draft data-server-error="%6$s" id="window-form">
                        <input type="hidden" name="action" value="saveWindow">
                        <label>Date<input type="date" name="date" value="%s" min="%s" required></label>
                        <label>Free from<input type="time" name="start" value="%s" step="60" required></label>
                        <label>Until<input type="time" name="end" value="%s" step="60" required></label>
                        <label class="window-budget">Daily study limit in minutes <span class="muted">(optional)</span>
                            <input type="number" name="minutes" value="%s" min="0" step="1" placeholder="Use the whole window for a new day">
                            <small id="window-budget-help">Leave blank to use this whole window on a new day. For an existing day, blank keeps its current limit.</small>
                        </label>
                        <div class="form-save-actions"><button>Save study time</button><button type="button" class="quiet" data-clear-form>Clear fields</button></div>
                    </form>
                    <p class="window-help">Example: free from 6–8 PM, but only want to study for 90 minutes? Enter 90 as the daily limit. Limits are shared across all exams.</p>
                    </div>
                """.formatted(escape(date), LocalDate.now(clock),
                        escape(windowError ? fields.getOrDefault("start", "") : ""),
                        escape(windowError ? fields.getOrDefault("end", "") : ""),
                        escape(windowError ? fields.getOrDefault("minutes", "") : ""), windowError));

        if (days.isEmpty()) {
            html.append("<p class=\"empty\">No study time saved yet. Add your first window above.</p>");
        } else {
            html.append("<h3>Your saved study days</h3>");
        }
        for (var day : days) {
            var slots = repository.findSlots(day.date());
            String key = day.date().toString();
            long done = completedByDay.getOrDefault(day.date(), 0L);
            long planned = plannedByDay.getOrDefault(day.date(), 0L);
            long left = Math.max(0, day.minutes() - done);
            boolean editing = inlineError && selectedDate.equals(key);
            String editedLimit = editing ? fields.getOrDefault("minutes", "") : Integer.toString(day.minutes());
            html.append("""
                    <article class="availability-day" id="availability-%1$s" data-study-date="%1$s" data-daily-limit="%2$d">
                        <header class="study-day-heading">
                            <div><h3>%3$s</h3><p>This limit covers the whole day, across all exams.</p></div>
                            <div class="limit-editor" data-inline-editor data-editing="%4$s" data-edit-form="limit-%1$s">
                                <button data-view type="button" class="secondary" data-start-edit aria-expanded="%4$s">Edit daily limit</button>
                                <form data-edit id="limit-%1$s" action="/availability" method="post" class="inline-actions study-limit-form">
                                    <input type="hidden" name="action" value="saveLimit">
                                    <input type="hidden" name="date" value="%1$s">
                                    <input type="hidden" name="existing" value="1">
                                    <label>Daily limit (minutes)<input type="number" name="minutes" value="%5$s" data-saved-value="%2$d" min="0" step="1" required><small>Use 0 for a day off from new study sessions.</small></label>
                                    <button>Save limit</button><button type="button" class="secondary" data-cancel-edit>Cancel</button>%6$s
                                </form>
                            </div>
                        </header>
                        <dl class="day-budget">
                            <div><dt>Daily limit</dt><dd>%2$d min</dd></div>
                            <div><dt>Already completed</dt><dd>%7$d min</dd></div>
                            <div class="allowance"><dt>Limit left after completed work</dt><dd>%8$d min</dd></div>
                        </dl>
                    """.formatted(key, day.minutes(), day.date().format(DATE), editing,
                            escape(editedLimit), editing ? errorBox(error) : "", done, left));

            if (day.date().isBefore(LocalDate.now(clock))) {
                html.append("<p class=\"window-help\">This day has passed. Add a future date for new study sessions.</p>");
            } else if (day.minutes() == 0) {
                html.append("<p class=\"budget-exhausted\">Day off: no new sessions will be scheduled here. Completed history stays saved.</p>");
            } else if (left == 0) {
                html.append("<p class=\"budget-exhausted\">Daily limit reached. Increase the limit or add a different day to fit more study time. Extra free hours alone won’t increase this allowance.</p>");
            }
            if (planned > 0) {
                html.append("<p class=\"window-help\">").append(planned)
                        .append(" minutes are already scheduled within this remaining allowance.</p>");
            }
            html.append("<p class=\"window-help\">The planner also needs unused free time before an exam. Saved windows:</p><div class=\"free-time-list\">");
            if (slots.isEmpty()) html.append("<span class=\"muted\">No windows on this day yet.</span>");
            for (var saved : slots) {
                var slot = saved.slot();
                html.append("""
                        <div class="free-time-chip"><span>%s – %s</span>
                            <form action="/availability" method="post">
                                <input type="hidden" name="action" value="deleteSlot">
                                <input type="hidden" name="date" value="%s">
                                <input type="hidden" name="slotId" value="%d">
                                <button class="quiet" aria-label="Remove free window %s to %s on %s">Remove</button>
                            </form>
                        </div>
                        """.formatted(slot.start().format(TIME), slot.end().format(TIME), key, saved.id(),
                                slot.start().format(TIME), slot.end().format(TIME), key));
            }
            html.append("</div><div class=\"day-actions\"><button type=\"button\" class=\"quiet\" data-add-window=\"")
                    .append(key).append("\">Add another window on this day</button>")
                    .append("<p>Changing study time means your plan needs to be updated.</p></div></article>");
        }
        return html.append("""
                    <footer class="step-footer"><button type="button" class="secondary" data-prev-step="2">← Back: topics</button>
                        <button type="button" data-next-step="4">Next: review my plan →</button></footer>
                </section>
                """).toString();
    }

    private static String escape(String value) { return ExamDashboard.escape(value); }
    private static String errorBox(String message) {
        return "<p class=\"error\" role=\"alert\">" + escape(message) + "</p>";
    }
}
