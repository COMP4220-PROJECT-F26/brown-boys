package ca.uwindsor.studyplanner.rescue.model;

public enum SessionStatus {
    PLANNED, MISSED, SIMULATED_MISSED, COMPLETED;

    /** Missed sessions are history, including explicitly simulated demonstrations. */
    public boolean isMissed() {
        return this == MISSED || this == SIMULATED_MISSED;
    }
}
