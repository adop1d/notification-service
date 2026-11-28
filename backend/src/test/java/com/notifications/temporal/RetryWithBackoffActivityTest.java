package com.notifications.temporal.activities;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T037: Unit test for retry exhaustion marking notification as failed.
 * RetryWithBackoffActivity.retryWithBackoff returns false when attempts exhausted,
 * so the workflow marks the notification 'failed'.
 */
class RetryWithBackoffActivityTest {

    @Test
    void retryExhaustedReturnsFalse() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity();

        boolean delivered = activity.retryWithBackoff("user-1", "title", "body", 1);

        // MVP stub returns false → notification will be marked failed
        assertFalse(delivered);
    }

    @Test
    void zeroAttemptsReturnsFalse() {
        RetryWithBackoffActivity activity = new RetryWithBackoffActivity();

        assertFalse(activity.retryWithBackoff("user-1", "title", "body", 0));
    }
}
