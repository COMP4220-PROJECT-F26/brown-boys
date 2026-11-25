package com.studyplanner;

import java.util.Map;

public final class TopicRow {

    private TopicRow() {}

    public static String render(
            TopicRepository.SavedTopic topic,
            String error,
            Map<String, String> fields) {

        return render(topic, error, fields, 0);
    }

    public static String render(
            TopicRepository.SavedTopic topic, String error,
            Map<String, String> fields, long completedMinutes) {

        boolean editing = !error.isEmpty()
                && "update".equals(fields.get("action"))
                && Long.toString(topic.id()).equals(fields.get("topicId"));

        String name = editing
                ? fields.getOrDefault("name", "") : topic.name();
        String confidence = editing
                ? fields.getOrDefault("confidence", "")
                : Integer.toString(topic.confidence());
        String minutes = editing
                ? fields.getOrDefault("minutes", "")
                : Integer.toString(topic.requiredMinutes());

        String errorHtml = editing
                ? "<p class=\"error\" role=\"alert\">"
                    + ExamDashboard.escape(error) + "</p>"
                : "";

        return """
                <tr class="topic-row" data-inline-editor
                    data-editing="%10$s" data-edit-form="topic-edit-%1$d">
                    <td>
                        <span data-view>%3$s</span>
                        <input data-edit form="topic-edit-%1$d"
                               name="name" aria-label="Topic name"
                               value="%6$s" data-saved-value="%3$s"
                               required %11$s>
                    </td>
                    <td>
                        <span data-view>%4$d / 5</span>
                        <input data-edit form="topic-edit-%1$d"
                               type="number" name="confidence"
                               aria-label="Confidence from 1 to 5"
                               min="1" max="5" step="1"
                               value="%7$s" data-saved-value="%4$d" required>
                    </td>
                    <td>
                        <span data-view>%5$d min total<small>%12$d completed · %13$d left</small></span>
                        <input data-edit form="topic-edit-%1$d"
                               type="number" name="minutes"
                               aria-label="Study minutes"
                               min="1" step="1"
                               value="%8$s" data-saved-value="%5$d" required>
                    </td>
                    <td class="topic-actions">
                        <div data-view class="inline-actions">
                            <button type="button" class="secondary"
                                    data-start-edit aria-expanded="false">
                                Edit
                            </button>
                            <form action="/topics" method="post"
                                  onsubmit="return confirm('Delete this topic?');">
                                <input type="hidden" name="action" value="delete">
                                <input type="hidden" name="examId" value="%2$d">
                                <input type="hidden" name="topicId" value="%1$d">
                                <button class="danger">Delete</button>
                            </form>
                        </div>

                        <form data-edit id="topic-edit-%1$d"
                              action="/topics" method="post"
                              class="inline-actions">
                            <input type="hidden" name="action" value="update">
                            <input type="hidden" name="examId" value="%2$d">
                            <input type="hidden" name="topicId" value="%1$d">
                            <button>Save</button>
                            <button type="button" class="secondary" data-cancel-edit>
                                Cancel
                            </button>
                            %9$s
                        </form>
                    </td>
                </tr>
                """.formatted(
                        topic.id(),
                        topic.examId(),
                        ExamDashboard.escape(topic.name()),
                        topic.confidence(),
                        topic.requiredMinutes(),
                        ExamDashboard.escape(name),
                        ExamDashboard.escape(confidence),
                        ExamDashboard.escape(minutes),
                        errorHtml,
                        editing,
                        editing ? "autofocus" : "",
                        completedMinutes,
                        Math.max(0, topic.requiredMinutes() - completedMinutes));
    }
}
