package com.notifications.ratelimit;

/** Result of a token-bucket check. */
public record RateLimitDecision(boolean allowed, long retryAfterSeconds, String scope) {

    public static RateLimitDecision permit() {
        return new RateLimitDecision(true, 0, "none");
    }

    public static RateLimitDecision reject(long retryAfterSeconds, String scope) {
        return new RateLimitDecision(false, Math.max(1, retryAfterSeconds), scope);
    }
}
