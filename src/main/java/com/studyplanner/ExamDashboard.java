package com.studyplanner;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

public final class ExamDashboard {
    private ExamDashboard() {}

    public static String render(
            ExamRepository exams, TopicRepository topics, Clock clock,
            String error, long errorExamId, Map<String, String> values)
            throws SQLException, IOException {
        return render(exams, topics, clock, error, errorExamId, values, Map.of());
    }

    public static String render(
            ExamRepository exams, TopicRepository topics, Clock clock,
            String error, long errorExamId, Map<String, String> values,
            Map<Long, Long> completedMinutes) throws SQLException, IOException {

        var savedExams = exams.findAll();
        var choices = new StringBuilder();
        var cards = new StringBuilder();
        var options = new StringBuilder();
        long topicCount = 0;
        long remainingTotal = 0;

        if (!savedExams.isEmpty()) choices.append("<h3>Your saved exams</h3>");

        for (var exam : savedExams) {
            var savedTopics = topics.findByExam(exam.id());
            long total = savedTopics.stream()
                    .mapToLong(TopicRepository.SavedTopic::requiredMinutes).sum();
            long completed = savedTopics.stream().mapToLong(t ->
                    completedMinutes.getOrDefault(t.id(), 0L)).sum();
            long remaining = Math.max(0, total - completed);
            topicCount += savedTopics.size();
            remainingTotal += remaining;

            choices.append("""
                    <article class="exam-card" id="exam-%1$d">
                        %2$s
                        <div class="exam-choice">
                            <small>%3$d topic(s) saved · %4$d min left to study</small>
                            <a class="button-link secondary" href="#topics-exam-%1$d">%5$s →</a>
                        </div>
                    </article>
                    """.formatted(exam.id(),
                            ExamHeader.render(exam, clock,
                                    errorExamId == 0 ? error : "", values),
                            savedTopics.size(), remaining,
                            savedTopics.isEmpty() ? "Add topics" : "Review topics"));

            options.append("<option value=\"").append(exam.id()).append("\">")
                    .append(escape(exam.name())).append("</option>");

            boolean selectedError = exam.id() == errorExamId;
            boolean addError = selectedError
                    && "add".equals(values.getOrDefault("action", "add"));
            var rows = new StringBuilder();
            for (var topic : savedTopics) {
                rows.append(TopicRow.render(topic, selectedError ? error : "",
                        selectedError ? values : Map.of(),
                        completedMinutes.getOrDefault(topic.id(), 0L)));
            }
            if (savedTopics.isEmpty()) {
                rows.append("<tr><td colspan=\"4\" class=\"empty\">"
                        + "No topics saved yet. Add your first topic below.</td></tr>");
            }
            cards.append("""
                    <article class="panel topic-card" id="topics-exam-%1$d"
                             data-topic-exam="%1$d" data-topic-count="%2$d">
                        <header class="topic-heading">
                            <div><h3>%3$s</h3><p>Exam: %4$s</p></div>
                            <a class="text-link" href="#exam-%1$d">Edit exam details</a>
                        </header>
                        <div class="topic-summary">
                            <span>%2$d topic(s) saved</span><span>%5$d min estimated in total</span>
                            <span>%6$d min completed · %7$d min left</span>
                        </div>
                        <div class="table-wrap"><table>
                            <thead><tr><th scope="col">Topic</th><th scope="col">Confidence</th>
                                <th scope="col">Study time</th><th scope="col">Actions</th></tr></thead>
                            <tbody>%8$s</tbody>
                        </table></div>
                        <div class="topic-add"><h4>Add a topic</h4>%9$s
                            <form action="/topics" method="post" class="topic-form" data-draft data-server-error="%14$s">
                                <input type="hidden" name="examId" value="%1$d">
                                <label>Topic name<input name="name" value="%10$s"
                                    placeholder="e.g. Derivatives" required %13$s>
                                    <small>One chapter, skill, or question type.</small></label>
                                <label>How confident are you?<select name="confidence" required>%11$s</select>
                                    <small>1 needs the most help; 5 feels comfortable.</small></label>
                                <label>Total study minutes<input type="number" name="minutes" value="%12$s"
                                    min="1" step="1" placeholder="e.g. 90" required>
                                    <small>Total time needed, including completed study.</small></label>
                                <div class="form-save-actions"><button>Save topic</button><button type="button" class="quiet" data-clear-form>Clear fields</button></div>
                            </form>
                        </div>
                    </article>
                    """.formatted(exam.id(), savedTopics.size(), escape(exam.name()),
                            exam.examDate(), total, completed, remaining, rows,
                            addError ? errorBox(error) : "",
                            escape(addError ? values.getOrDefault("name", "") : ""),
                            confidenceOptions(addError ? values.getOrDefault("confidence", "") : ""),
                            escape(addError ? values.getOrDefault("minutes", "") : ""),
                            addError ? "autofocus" : "", addError));
        }

        String selector = savedExams.isEmpty()
                ? "<p class=\"notice\">Start by <a href=\"#exams\">saving an exam in step 1</a>. "
                  + "Then you can add its topics here.</p>"
                : "<label class=\"topic-selector\">Topics for which exam?"
                  + "<select id=\"topic-exam-selector\">" + options + "</select></label>";
        boolean editingExam = errorExamId == 0 && savedExams.stream()
                .anyMatch(exam -> Long.toString(exam.id()).equals(values.get("id")));
        boolean newExamError = !error.isEmpty() && errorExamId == 0 && !editingExam;

        return resource("index.html")
                .replace("<!--STYLES-->", resource("guided.css"))
                .replace("<!--TODAY-->", LocalDate.now(clock).toString())
                .replace("<!--HAS_EXAMS-->", Boolean.toString(!savedExams.isEmpty()))
                .replace("<!--HAS_TOPICS-->", Boolean.toString(topicCount > 0))
                .replace("<!--ERROR_EXAM-->", Long.toString(errorExamId))
                .replace("<!--ERROR-->", newExamError ? errorBox(error) : "")
                .replace("<!--EXAM_FORM_ERROR-->", Boolean.toString(newExamError))
                .replace("<!--EXAM_NAME-->", escape(newExamError ? values.getOrDefault("name", "") : ""))
                .replace("<!--EXAM_DATE-->", escape(newExamError ? values.getOrDefault("examDate", "") : ""))
                .replace("<!--EXAM_CHOICES-->", choices.toString())
                .replace("<!--TOPIC_SELECTOR-->", selector)
                .replace("<!--EXAMS-->", cards.toString())
                .replace("<!--REVIEW_SUMMARY-->", """
                        <div><strong>%d</strong><span>Exam(s) saved</span></div>
                        <div><strong>%d</strong><span>Topic(s) saved</span></div>
                        <div><strong>%d min</strong><span>Study work left</span></div>
                        """.formatted(savedExams.size(), topicCount, remainingTotal))
                .replace("</body>", "<script>" + resource("inline-editing.js")
                        + "</script><script>" + resource("guided.js") + "</script></body>");
    }

    private static String resource(String name) throws IOException {
        try (InputStream input = ExamDashboard.class.getResourceAsStream("/static/" + name)) {
            if (input == null) throw new IOException("Cannot find interface resource: " + name);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static String confidenceOptions(String selected) {
        StringBuilder options = new StringBuilder("<option value=\"\">Choose confidence</option>");
        String[] labels = {"", "1 — Need a lot of help", "2 — Need some practice",
                "3 — Getting there", "4 — Mostly confident", "5 — Very confident"};
        for (int value = 1; value <= 5; value++) {
            options.append("<option value=\"").append(value).append("\"");
            if (Integer.toString(value).equals(selected)) options.append(" selected");
            options.append(">").append(labels[value]).append("</option>");
        }
        return options.toString();
    }

    private static String errorBox(String message) {
        return message.isEmpty() ? "" : "<p class=\"error\" role=\"alert\">" + escape(message) + "</p>";
    }

    static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
