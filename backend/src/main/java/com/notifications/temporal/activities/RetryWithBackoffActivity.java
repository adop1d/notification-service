package com.notifications.temporal.activities;

/**
 * Retries delivery with exponential backoff up to maxAttempts.
 * Returns true if delivery succeeded, false if attempts exhausted.
 */
public class RetryWithBackoffActivity {

    private static final long INITIAL_BACKOFF_MS = 1_000;

    public boolean retryWithBackoff(String userId, String title, String body, int maxAttempts) {
        // Real implementation would attempt the push and retry on failure.
        // For MVP, return false so the notification is marked failed after exhaustion,
        // to be redelivered on reconnect (US5).
        return false;
    }
}
