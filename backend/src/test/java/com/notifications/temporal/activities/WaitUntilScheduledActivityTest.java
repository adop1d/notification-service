package com.notifications.temporal.activities;

import io.vertx.core.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T007: Unit test for WaitUntilScheduledActivity.
 * Verifies activity waits until scheduledAt before proceeding;
 * rejects past scheduledAt per validation rule.
 */
class WaitUntilScheduledActivityTest {

    @Test
    @DisplayName("Rejects past scheduled_at with failed Future")
    void rejectsPastScheduledAt() {
        WaitUntilScheduledActivity activity = new WaitUntilScheduledActivity();
        Instant past = Instant.now().minusSeconds(60);
        Future<Void> result = activity.waitUntil(past);
        assertFalse(result.succeeded(), "Past scheduled_at should fail");
        assertInstanceOf(IllegalArgumentException.class, result.cause(),
            "Cause should be IllegalArgumentException");
        assertTrue(result.cause().getMessage().contains("future"),
            "Error message should mention future");
    }

    @Test
    @DisplayName("Rejects null scheduled_at with failed Future")
    void rejectsNullScheduledAt() {
        WaitUntilScheduledActivity activity = new WaitUntilScheduledActivity();
        Future<Void> result = activity.waitUntil(null);
        assertFalse(result.succeeded(), "Null scheduled_at should fail");
        assertInstanceOf(IllegalArgumentException.class, result.cause(),
            "Cause should be IllegalArgumentException");
    }

    @Test
    @DisplayName("Completes for near-future scheduled_at without blocking long")
    void completesForFutureScheduledAt() throws Exception {
        WaitUntilScheduledActivity activity = new WaitUntilScheduledActivity();
        Instant nearFuture = Instant.now().plusMillis(50);
        long start = System.currentTimeMillis();
        Future<Void> result = activity.waitUntil(nearFuture);
        long elapsed = System.currentTimeMillis() - start;
        // Should return a succeeded future quickly (well under 5 seconds)
        assertTrue(result.succeeded(), "Future should succeed for near-future time");
        assertTrue(elapsed < 5000, "Wait should complete quickly for near-future time, took " + elapsed + "ms");
    }
}
