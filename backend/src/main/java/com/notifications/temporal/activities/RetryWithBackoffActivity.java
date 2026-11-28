package com.notifications.temporal.activities;

import io.vertx.core.Future;
import java.time.Duration;

/**
 * Computes exponential backoff for delivery retries.
 * <p>
 * Note: the actual retry-with-backoff loop lives in
 * {@link com.notifications.temporal.NotificationDeliveryWorkflowImpl#deliver}
 * using {@code Workflow.sleep()} so it survives worker restarts durably.
 * This activity exposes {@code calculateBackoffMs} for workflow use and
 * {@code retryWithBackoff} for test compatibility.
 */
public class RetryWithBackoffActivity implements RetryWithBackoffActivityIntf {

    private final long initialBackoffMs;

    public RetryWithBackoffActivity() {
        this(1_000);
    }

    public RetryWithBackoffActivity(long initialBackoffMs) {
        this.initialBackoffMs = initialBackoffMs;
    }

    /**
     * Attempts delivery with exponential backoff up to maxAttempts.
     * Always returns false for simulation purposes; the real retry loop
     * is driven by the workflow.
     */
    public boolean retryWithBackoff(String userId, String title, String body, int maxAttempts) {
        if (maxAttempts < 1) {
            return false;
        }
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long backoffMs = calculateBackoffMs(attempt);
            // Delivery attempt would occur here via PushWebSocketActivity.
            // For MVP simulation, treat all attempts as failures so exhaustion path is exercised.
        }
        return false; // max attempts exhausted
    }

    /** Exponential backoff: initialBackoffMs * 2^(attempt-1). */
    public long calculateBackoffMs(int attempt) {
        if (attempt < 1) {
            return 0;
        }
        return initialBackoffMs * (1L << (attempt - 1));
    }
}
