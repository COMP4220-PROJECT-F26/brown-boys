package com.studyplanner;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class TopicTest {

    @Test
    public void validTopicKeepsItsDetails() {
        Topic topic = new Topic(1, "Derivatives", 2, 90);

        assertEquals(1L, topic.getExamId());
        assertEquals("Derivatives", topic.getName());
        assertEquals(2, topic.getConfidence());
        assertEquals(90, topic.getRequiredMinutes());
    }

    @Test
    public void acceptsConfidenceBoundariesAndOneMinute() {
        for (int confidence : new int[]{1, 5}) {
            Topic topic = new Topic(1, "Derivatives", confidence, 1);

            assertEquals(confidence, topic.getConfidence());
            assertEquals(1, topic.getRequiredMinutes());
        }
    }

    @Test
    public void rejectsMissingNames() {
        assertThrows(IllegalArgumentException.class,
                () -> new Topic(1, null, 2, 90));

        assertThrows(IllegalArgumentException.class,
                () -> new Topic(1, "   ", 2, 90));
    }

    @Test
    public void rejectsConfidenceOutsideScale() {
        for (int confidence : new int[]{0, 6}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Topic(1, "Derivatives", confidence, 90));
        }
    }

    @Test
    public void rejectsNonPositiveStudyTime() {
        for (int minutes : new int[]{0, -1}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Topic(1, "Derivatives", 2, minutes));
        }
    }

    @Test
    public void rejectsInvalidExamId() {
        for (long examId : new long[]{0, -1}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Topic(examId, "Derivatives", 2, 90));
        }
    }
}
