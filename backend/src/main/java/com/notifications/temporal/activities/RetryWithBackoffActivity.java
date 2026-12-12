package com.notifications.temporal.activities;

import io.vertx.core.Future;
import java.time.Duration;

/**
 * Computes exponential backoff for delivery retries.
 * <p>
 * The retry loop lives in
 * {@link com.notifications.temporal.NotificationDeliveryWorkflowImpl#deliver}
 * so it survives worker restarts durably.
 */
public class RetryWithBackoffActivity implements RetryWithBackoffActivityIntf {

    private final long initialBackoffMs;

    public RetryWithBackoffActivity() {
        this(1_000);
    }

    public RetryWithBackoffActivity(long initialBackoffMs) {
        this.initialBackoffMs = initialBackoffMs;
    }

    /** Exponential backoff: initialBackoffMs * 2^(attempt-1), capped at 30 s. */
    public long calculateBackoffMs(int attempt) {
        if (attempt < 1) {
            return 0;
        }
        return Math.min(30_000, initialBackoffMs * (1L << (attempt - 1)));
    }
}
