package com.studyplanner;

public final class Topic {

    private final long examId;
    private final String name;
    private final int confidence;
    private final int requiredMinutes;

    public Topic(long examId, String name,
                 int confidence, int requiredMinutes) {

        if (examId <= 0) {
            throw new IllegalArgumentException(
                    "Please select a valid exam.");
        }

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Please enter a topic name.");
        }

        if (confidence < 1 || confidence > 5) {
            throw new IllegalArgumentException(
                    "Confidence must be between 1 and 5.");
        }

        if (requiredMinutes <= 0) {
            throw new IllegalArgumentException(
                    "Study time must be greater than zero.");
        }

        this.examId = examId;
        this.name = name.strip();
        this.confidence = confidence;
        this.requiredMinutes = requiredMinutes;
    }

    public long getExamId() {
        return examId;
    }

    public String getName() {
        return name;
    }

    public int getConfidence() {
        return confidence;
    }

    public int getRequiredMinutes() {
        return requiredMinutes;
    }
}
