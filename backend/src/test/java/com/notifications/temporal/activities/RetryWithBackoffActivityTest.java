package com.notifications.temporal.activities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T011: Unit test for RetryWithBackoffActivity.
 * Verifies backoff between attempts and respects max_attempts (default 5).
 */
class RetryWithBackoffActivityTest {

    @Test
    @DisplayName("Returns false when max attempts exhausted (default 5)")
    void retryExhaustedReturnsFalse() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity(1); // 1ms initial backoff for fast test
        boolean delivered = activity.retryWithBackoff("user-1", "title", "body", 5);
        assertFalse(delivered, "Should return false when max attempts exhausted");
    }

    @Test
    @DisplayName("Returns false when maxAttempts is 0")
    void zeroAttemptsReturnsFalse() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity(1);
        assertFalse(activity.retryWithBackoff("user-1", "title", "body", 0),
            "Should return false when maxAttempts is 0");
    }

    @Test
    @DisplayName("Respects max_attempts parameter")
    void respectsMaxAttempts() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity(1);
        boolean delivered = activity.retryWithBackoff("user-1", "title", "body", 3);
        assertFalse(delivered, "Should return false after 3 attempts");
    }

    @Test
    @DisplayName("Calculates exponential backoff")
    void calculatesExponentialBackoff() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity(100);
        assertEquals(100L, activity.calculateBackoffMs(1));
        assertEquals(200L, activity.calculateBackoffMs(2));
        assertEquals(400L, activity.calculateBackoffMs(3));
        assertEquals(800L, activity.calculateBackoffMs(4));
        assertEquals(1600L, activity.calculateBackoffMs(5));
    }
}
