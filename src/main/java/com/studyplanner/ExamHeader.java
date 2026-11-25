package com.studyplanner;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

public final class ExamHeader {
    private ExamHeader() {}

    public static String render(ExamRepository.SavedExam exam, Clock clock) {
        return render(exam, clock, "", Map.of());
    }

    public static String render(ExamRepository.SavedExam exam, Clock clock,
                                String error, Map<String, String> fields) {
        boolean editing = !error.isEmpty() && Long.toString(exam.id()).equals(fields.get("id"));
        String name = editing ? fields.getOrDefault("name", "") : exam.name();
        String date = editing ? fields.getOrDefault("examDate", "") : exam.examDate().toString();
        String errorHtml = editing ? "<p class=\"error\" role=\"alert\">"
                + ExamDashboard.escape(error) + "</p>" : "";
        return """
                <header class="exam-header" data-inline-editor
                        data-editing="%5$s" data-edit-form="exam-edit-%1$d">
                    <div class="exam-fields">
                        <h3 data-view>%2$s</h3><p data-view>Exam date: %3$s</p>
                        <label data-edit>Exam name
                            <input form="exam-edit-%1$d" name="name" value="%6$s"
                                   data-saved-value="%2$s" required %9$s>
                        </label>
                        <label data-edit>Exam date
                            <input form="exam-edit-%1$d" type="date" name="examDate"
                                   value="%7$s" data-saved-value="%3$s" min="%4$s" required>
                        </label>
                    </div>
                    <div class="exam-tools">
                        <div data-view class="inline-actions">
                            <button type="button" class="secondary" data-start-edit aria-expanded="%5$s">Edit exam</button>
                            <form action="/exams/delete" method="post"
                                  onsubmit="return confirm('Delete this exam and its topics? Completed history will stay saved.');">
                                <input type="hidden" name="id" value="%1$d">
                                <button class="danger">Delete exam</button>
                            </form>
                        </div>
                        <form data-edit id="exam-edit-%1$d" action="/exams/update" method="post" class="inline-actions">
                            <input type="hidden" name="id" value="%1$d">
                            <button>Save</button>
                            <button type="button" class="secondary" data-cancel-edit>Cancel</button>%8$s
                        </form>
                    </div>
                </header>
                """.formatted(exam.id(), ExamDashboard.escape(exam.name()), exam.examDate(),
                        LocalDate.now(clock), editing, ExamDashboard.escape(name),
                        ExamDashboard.escape(date), errorHtml, editing ? "autofocus" : "");
    }
}
