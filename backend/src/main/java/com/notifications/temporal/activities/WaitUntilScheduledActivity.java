package com.notifications.temporal.activities;

import io.vertx.core.Future;
import java.time.Instant;
import java.time.Duration;

/**
 * Waits until the scheduled delivery time.
 * <p>
 * Activities run on worker threads and can block, so this performs a bounded wait.
 * For waits longer than the activity start-to-close timeout (5 minutes), the workflow
 * should use {@code Workflow.sleep()} instead of this activity, since that survives
 * worker restarts durably.
 */
public class WaitUntilScheduledActivity implements WaitUntilScheduledActivityIntf {

    private static final long MAX_WAIT_MS = Duration.ofMinutes(4).toMillis();

    @Override
    public Future<Void> waitUntil(Instant scheduledAt) {
        if (scheduledAt == null) {
            return Future.failedFuture(new IllegalArgumentException("scheduled_at must not be null"));
        }
        Instant now = Instant.now();
        if (!scheduledAt.isAfter(now)) {
            return Future.failedFuture(new IllegalArgumentException(
                "scheduled_at must be in the future (rejected if past)"));
        }

        long waitMs = Duration.between(now, scheduledAt).toMillis();
        if (waitMs <= 0) {
            return Future.succeededFuture();
        }

        if (waitMs > MAX_WAIT_MS) {
            return Future.failedFuture(new IllegalArgumentException(
                "scheduled_at is more than 4 minutes in the future; use Workflow.sleep() in the workflow instead"));
        }

        try {
            Thread.sleep(waitMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Future.failedFuture(e);
        }

        return Future.succeededFuture();
    }
}
