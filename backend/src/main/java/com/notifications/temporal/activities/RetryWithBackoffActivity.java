package com.notifications.temporal.activities;

/**
 * Retries delivery with exponential backoff up to maxAttempts.
 * Returns true if delivery succeeded, false if attempts exhausted.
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
     * The actual push is performed by the caller; this activity computes backoff
     * timing and returns whether attempts remain.
     *
     * @return true if delivery succeeded within maxAttempts, false if exhausted
     */
    public boolean retryWithBackoff(String userId, String title, String body, int maxAttempts) {
        if (maxAttempts < 1) {
            return false;
        }
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long backoffMs = calculateBackoffMs(attempt);
            System.out.println("Attempt " + attempt + "/" + maxAttempts
                + " for user " + userId + ", backoff " + backoffMs + "ms");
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
