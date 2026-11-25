package com.studyplanner;

import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public final class PlanningService {

    private final ExamRepository exams;
    private final TopicRepository topics;
    private final AvailabilityRepository availability;
    private final PlanRepository plans;
    private final Clock clock;

    public PlanningService(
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

    public PlanRepository.SavedPlan generate() throws SQLException {
        var completed = new ArrayList<StudyPlanner.Session>();
        var completedMinutes = new HashMap<Long, Long>();

        var savedSessions = plans.read()
                .map(PlanRepository.SavedPlan::sessions)
                .orElseGet(List::of);

        for (var saved : savedSessions) {
            if (saved.status() == PlanRepository.Status.COMPLETED) {
                var session = saved.session();
                completed.add(session);
                completedMinutes.merge(
                        session.task().topicId(),
                        (long) session.minutes(),
                        Long::sum);
            }
        }

        var tasks = new ArrayList<StudyPlanner.Task>();

        for (var exam : exams.findAll()) {
            for (var topic : topics.findByExam(exam.id())) {
                long done = completedMinutes.getOrDefault(topic.id(), 0L);

                if (done > topic.requiredMinutes()) {
                    throw new IllegalArgumentException(
                            "Study time cannot be below the minutes "
                            + "already completed for " + topic.name() + ".");
                }

                int remaining = (int) (topic.requiredMinutes() - done);

                tasks.add(new StudyPlanner.Task(
                        exam.id(), topic.id(),
                        exam.name(), topic.name(),
                        exam.examDate(), topic.confidence(),
                        remaining));
            }
        }

        if (tasks.isEmpty() && completed.isEmpty()) {
            throw new IllegalArgumentException(
                    "Add an exam with at least one topic first.");
        }

        var limits = availability.findLimits();
        var slots = new ArrayList<AvailabilitySlot>();

        for (var limit : limits) {
            for (var saved : availability.findSlots(limit.date())) {
                slots.add(saved.slot());
            }
        }

        var plan = new StudyPlanner().generate(
                tasks, slots, limits, completed, clock);

        plans.replace(plan, clock.instant());
        return plans.read().orElseThrow();
    }

    public PlanRepository.SavedPlan complete(long id) throws SQLException {
        if (id <= 0) {
            throw new IllegalArgumentException(
                    "Please select a valid study session.");
        }

        var plan = plans.read().orElseThrow(() ->
                new IllegalArgumentException(
                        "Generate a study plan first."));

        var selected = plan.sessions().stream()
                .filter(saved -> saved.id() == id)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "That session no longer exists. Refresh the page."));

        if (selected.status() == PlanRepository.Status.COMPLETED) {
            return plan;
        }

        if (plan.stale()) {
            throw new IllegalArgumentException(
                    "Your study details changed. "
                    + "Generate an updated plan first.");
        }

        if (selected.status() != PlanRepository.Status.PLANNED) {
            throw new IllegalArgumentException(
                    "Only a planned session can be marked completed.");
        }

        if (!plans.markCompleted(id)) {
            throw new IllegalArgumentException(
                    "The session changed. Refresh the page and try again.");
        }

        return plans.read().orElseThrow();
    }
}
