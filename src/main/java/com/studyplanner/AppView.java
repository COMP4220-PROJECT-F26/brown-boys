package com.studyplanner;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Map;

public final class AppView {

    private final ExamRepository exams;
    private final TopicRepository topics;
    private final AvailabilityRepository availability;
    private final PlanRepository plans;
    private final Clock clock;

    public AppView(
            ExamRepository exams,
            TopicRepository topics,
            AvailabilityRepository availability,
            PlanRepository plans,
            Clock clock) {

        this.exams = exams;
        this.topics = topics;
        this.availability = availability;
        this.plans = plans;
        this.clock = clock;
    }

    public String examError(String error) throws IOException, SQLException {
        return examError(error, Map.of());
    }

    public String examError(String error, Map<String, String> fields)
            throws IOException, SQLException {
        return render(error, 0, fields, "", Map.of(), "");
    }

    public String topicError(
            String error, long examId, Map<String, String> fields)
            throws IOException, SQLException {

        return render(error, examId, fields, "", Map.of(), "");
    }

    public String availabilityError(
            String error, Map<String, String> fields)
            throws IOException, SQLException {

        return render("", 0, Map.of(), error, fields, "");
    }

    public String planError(String error) throws IOException, SQLException {
        return render("", 0, Map.of(), "", Map.of(), error);
    }

    private String render(
            String topicError, long examId, Map<String, String> topicFields,
            String availabilityError, Map<String, String> availabilityFields,
            String planError) throws IOException, SQLException {

        var savedPlan = plans.read();
        var completedMinutes = new java.util.HashMap<Long, Long>();
        var completedByDay = new java.util.HashMap<java.time.LocalDate, Long>();
        var plannedByDay = new java.util.HashMap<java.time.LocalDate, Long>();
        if (savedPlan.isPresent()) {
            var plan = savedPlan.orElseThrow();
            for (var saved : plan.sessions()) {
                var session = saved.session();
                if (saved.status() == PlanRepository.Status.COMPLETED) {
                    completedMinutes.merge(session.task().topicId(), (long) session.minutes(), Long::sum);
                    completedByDay.merge(session.start().toLocalDate(), (long) session.minutes(), Long::sum);
                } else if (!plan.stale() && saved.status() == PlanRepository.Status.PLANNED) {
                    plannedByDay.merge(session.start().toLocalDate(), (long) session.minutes(), Long::sum);
                }
            }
        }
        String page = ExamDashboard.render(
                exams, topics, clock, topicError, examId, topicFields, completedMinutes);
        int errorStep = !planError.isEmpty() ? 4 : !availabilityError.isEmpty() ? 3
                : !topicError.isEmpty() ? (examId > 0 ? 2 : 1) : 0;
        page = page.replace("<!--INITIAL_STEP-->", Integer.toString(errorStep));

        page = page.replace("<!--AVAILABILITY-->",
                StudyTimeSetup.wrap(AvailabilitySection.render(
                        availability, clock, availabilityError, availabilityFields, completedByDay, plannedByDay)));

        return page.replace("<!--STUDY_PLAN-->",
                StudyPlanSection.render(plans, clock, planError));
    }
}
