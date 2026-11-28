package ca.uwindsor.studyplanner.mockexam.model;

public enum AttemptStatus {
    RUNNING, PAUSED, FINISHED, TIME_UP;

    public boolean isActive() {
        return this == RUNNING || this == PAUSED;
    }
}
