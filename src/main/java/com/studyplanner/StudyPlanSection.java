package com.studyplanner;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

public final class StudyPlanSection {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.ENGLISH);

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private static final DateTimeFormatter GENERATED =
            DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.ENGLISH);

    private StudyPlanSection() {}

    public static String render(
            PlanRepository repository, Clock clock, String error)
            throws SQLException {

        var saved = repository.read();

        var html = new StringBuilder("""
                <section class="panel study-plan">
                    <header class="plan-header">
                        <div>
                            <h3>Build your schedule</h3>
                            <p>We’ll schedule earlier exams first, then less confident topics.
                            Your free windows and daily limits set how much can fit.</p>
                        </div>
                        <form action="/plan" method="post">
                            <button>Generate study plan</button>
                        </form>
                    </header>
                """);

        if (!error.isEmpty()) {
            html.append("<p class=\"error\" role=\"alert\">")
                    .append(escape(error)).append("</p>");
        }

        if (saved.isEmpty()) {
            return html.append("""
                    <div class="plan-notice">Ready when you are. Use <strong>Generate study plan</strong>
                    to turn your saved details into sessions. If some work cannot fit, we’ll show it here.</div></section>
                    """).toString();
        }

        var plan = saved.orElseThrow();

        var completed = plan.sessions().stream()
                .filter(s -> s.status() == PlanRepository.Status.COMPLETED)
                .toList();

        long done = completed.stream()
                .mapToLong(s -> s.session().minutes()).sum();

        if (plan.stale()) {
            html.append("""
                    <div class="plan-notice">
                        <strong>Your study details changed.</strong>
                        Generate an updated plan to use your latest information.
                        Your completed work is still saved. Use Generate study plan to refresh the schedule.
                    </div>
                    """);

            appendHistory(html, completed, done);
            return html.append("</section>").toString();
        }

        var planned = plan.sessions().stream()
                .filter(s -> s.status() == PlanRepository.Status.PLANNED)
                .toList();

        long scheduled = planned.stream()
                .mapToLong(s -> s.session().minutes()).sum();

        long unfinished = plan.shortfalls().stream()
                .mapToLong(StudyPlanner.Shortfall::minutes).sum();

        html.append("""
                <p class="generated-label">Last generated %s</p>
                <div class="plan-totals">
                    <div><strong>%d min</strong><span>Scheduled</span></div>
                    <div><strong>%d min</strong><span>Doesn’t fit yet</span></div>
                    <div><strong>%d min</strong><span>Completed</span></div>
                </div>
                """.formatted(
                        plan.generatedAt().atZone(clock.getZone()).format(GENERATED),
                        scheduled, unfinished, done));

        html.append("<h3>Planned sessions</h3>");
        appendSessions(html, planned, false);

        if (planned.isEmpty()) {
            html.append(plan.shortfalls().isEmpty()
                    ? "<p class=\"plan-notice\">No study work remains to schedule.</p>"
                    : "<p class=\"plan-notice\">No sessions were scheduled. Check that your "
                      + "free hours are in the future and before your exam dates.</p>");
        }

        appendShortfalls(html, plan, clock);
        appendHistory(html, completed, done);

        return html.append("</section>").toString();
    }

    private static void appendSessions(
            StringBuilder html,
            List<PlanRepository.SavedSession> sessions,
            boolean completed) {

        LocalDate previousDate = null;

        for (var saved : sessions) {
            var session = saved.session();
            var date = session.start().toLocalDate();

            if (!date.equals(previousDate)) {
                html.append("<h4 class=\"plan-day\">")
                        .append(date.format(DAY)).append("</h4>");
                previousDate = date;
            }

            html.append("""
                    <article class="session-row session-entry">
                        <div class="session-time">%s – %s</div>
                        <div class="session-topic">
                            <strong>%s</strong>
                            <span class="muted">%s</span>
                        </div>
                        <span class="session-length">%d min</span>
                    """.formatted(
                            session.start().format(TIME),
                            session.end().format(TIME),
                            escape(session.task().topicName()),
                            escape(session.task().examName()),
                            session.minutes()));

            if (completed) {
                html.append("<span class=\"completed-badge\">Completed</span>");
            } else {
                html.append("""
                        <form action="/plan/complete" method="post">
                            <input type="hidden" name="id" value="%d">
                            <button class="secondary">Mark completed</button>
                        </form>
                        """.formatted(saved.id()));
            }

            html.append("</article>");
        }
    }

    private static void appendHistory(
            StringBuilder html,
            List<PlanRepository.SavedSession> completed,
            long done) {

        html.append("<div class=\"completed-history\"><h3>Completed history</h3>");

        if (completed.isEmpty()) {
            html.append("<p class=\"muted\">No completed sessions yet. "
                    + "After studying, mark a planned session completed.</p>");
        } else {
            html.append("<p class=\"muted\">").append(done)
                    .append(" minutes completed. This history stays saved when you rebuild "
                            + "your plan. Times below are the sessions’ scheduled times.</p>");

            appendSessions(html, completed, true);
        }

        html.append("</div>");
    }

    private static void appendShortfalls(
            StringBuilder html, PlanRepository.SavedPlan plan, Clock clock) {

        if (plan.shortfalls().isEmpty()) return;

        html.append("""
                <div class="plan-shortfalls">
                    <h3>Some study time still needs a place</h3>
                    <p>Try adding free time before the exam, increasing a daily limit,
                    or adjusting a study estimate to reflect the work you need.</p>
                """);

        var totals = new LinkedHashMap<Long, Long>();

        for (var item : plan.shortfalls()) {
            totals.merge(item.task().examId(), (long) item.minutes(), Long::sum);
        }

        for (var entry : totals.entrySet()) {
            var items = plan.shortfalls().stream()
                    .filter(item -> item.task().examId() == entry.getKey())
                    .toList();

            var task = items.get(0).task();

            html.append("<h4>").append(escape(task.examName())).append(" — ")
                    .append(entry.getValue()).append(" min left</h4>");

            if (!task.examDate().isAfter(LocalDate.now(clock))) {
                html.append("<p>This exam is today or has passed. "
                        + "Choose a future exam date to schedule study time.</p>");
            }

            html.append("<ul>");

            for (var item : items) {
                html.append("<li>").append(escape(item.task().topicName()))
                        .append(": ").append(item.minutes()).append(" min</li>");
            }

            html.append("</ul>");
        }

        html.append("<div class=\"shortfall-actions\"><a class=\"text-link\" href=\"#availability\">Change study time →</a>"
                + "<a class=\"text-link\" href=\"#topics\">Review topic estimates →</a></div></div>");
    }

    private static String escape(String value) {
        return ExamDashboard.escape(value);
    }
}
