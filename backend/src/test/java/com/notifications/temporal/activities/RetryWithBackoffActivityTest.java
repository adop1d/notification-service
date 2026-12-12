package com.notifications.temporal.activities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit test for RetryWithBackoffActivity.
 * Verifies exponential backoff between attempts.
 */
class RetryWithBackoffActivityTest {

    @Test
    @DisplayName("Calculates exponential backoff")
    void calculatesExponentialBackoff() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity(100);
        assertEquals(100L, activity.calculateBackoffMs(1));
        assertEquals(200L, activity.calculateBackoffMs(2));
        assertEquals(400L, activity.calculateBackoffMs(3));
        assertEquals(800L, activity.calculateBackoffMs(4));
        assertEquals(1600L, activity.calculateBackoffMs(5));
        assertEquals(30_000L, activity.calculateBackoffMs(20), "Backoff is capped at 30 s");
    }
}
