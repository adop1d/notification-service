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

    /** Exponential backoff: initialBackoffMs * 2^(attempt-1). */
    public long calculateBackoffMs(int attempt) {
        if (attempt < 1) {
            return 0;
        }
        return initialBackoffMs * (1L << (attempt - 1));
    }

}
