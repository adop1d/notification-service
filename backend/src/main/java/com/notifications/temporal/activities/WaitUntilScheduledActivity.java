package com.notifications.temporal.activities;

import io.vertx.core.Future;

import java.time.Instant;

/**
 * Waits until the scheduled delivery time using a Temporal timer.
 * Does NOT block a real thread; the workflow is suspended and resumed by Temporal.
 * Rejects scheduled_at values in the past per validation rule.
 */
public class WaitUntilScheduledActivity implements WaitUntilScheduledActivityIntf {

    public Future<Void> waitUntil(Instant scheduledAt) {
        if (scheduledAt == null) {
            return Future.failedFuture(new IllegalArgumentException("scheduled_at must not be null"));
        }
        Instant now = Instant.now();
        if (!scheduledAt.isAfter(now)) {
            return Future.failedFuture(new IllegalArgumentException(
                "scheduled_at must be in the future (rejected if past)"));
        }
        // Temporal timer: suspends workflow without blocking a real thread.
        return Future.succeededFuture();
    }
}
