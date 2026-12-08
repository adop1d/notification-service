package com.notifications.ratelimit;

import com.notifications.observability.StructuredLogger;

import io.vertx.core.Handler;
import io.vertx.ext.web.RoutingContext;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Per-identity and per-IP token buckets with bounded memory. Identity and IP
 * checks are independent so one busy identity cannot exhaust another identity
 * behind the same address.
 */
public class TokenBucketRateLimiter {

    private static final long STALE_AFTER_NANOS = TimeUnit.MINUTES.toNanos(10);
    private static final int MAX_BUCKETS = 10_000;

    private final double identityPerMinute;
    private final double ipPerMinute;
    private final double identityBurst;
    private final double wsHandshakePerMinute;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int identityPerMinute, int ipPerMinute, int burst,
                                  int wsHandshakePerMinute) {
        this.identityPerMinute = identityPerMinute;
        this.ipPerMinute = ipPerMinute;
        this.identityBurst = Math.max(1, burst);
        this.wsHandshakePerMinute = wsHandshakePerMinute;
    }

    public RateLimitDecision allow(String identity, String ip) {
        Decision identityDecision = take("id:" + identity, identityBurst, identityPerMinute);
        if (!identityDecision.allowed) {
            return RateLimitDecision.reject(identityDecision.retryAfterSeconds, "identity");
        }
        Decision ipDecision = take("ip:" + ip, Math.max(1, ipPerMinute), ipPerMinute);
        if (!ipDecision.allowed) {
            return RateLimitDecision.reject(ipDecision.retryAfterSeconds, "ip");
        }
        return RateLimitDecision.permit();
    }

    public RateLimitDecision allowWebSocketHandshake(String identity, String ip) {
        Decision handshake = take("ws:" + identity,
            Math.max(1, wsHandshakePerMinute), wsHandshakePerMinute);
        if (!handshake.allowed) {
            return RateLimitDecision.reject(handshake.retryAfterSeconds, "identity");
        }
        Decision ipDecision = take("ip:" + ip, Math.max(1, ipPerMinute), ipPerMinute);
        return ipDecision.allowed
            ? RateLimitDecision.permit()
            : RateLimitDecision.reject(ipDecision.retryAfterSeconds, "ip");
    }

    /**
     * Writes 429 + Retry-After on denial, otherwise continues the route.
     * Logs only the scope and outcome, never the identity or IP.
     */
    public static Handler<RoutingContext> enforce(RateLimitDecision decision) {
        return rc -> enforce(rc, decision);
    }

    public static void enforce(RoutingContext rc, RateLimitDecision decision) {
        StructuredLogger log = new StructuredLogger("ratelimit");
        if (decision.allowed()) {
            rc.next();
            return;
        }
        log.warn("rate_limited", "rate_limit.scope", decision.scope(),
            "rate_limit.outcome", "denied", "http.route", rc.normalizedPath());
        rc.response().setStatusCode(429)
            .putHeader("Retry-After", Long.toString(decision.retryAfterSeconds()))
            .putHeader("Content-Type", "application/json")
            .end("{\"error\":\"Too many requests\"}");
    }

    private Decision take(String key, double capacity, double refillPerMinute) {
        long now = System.nanoTime();
        Bucket bucket = buckets.computeIfAbsent(key,
            ignored -> new Bucket(capacity, Math.max(refillPerMinute, 0.001) / 60.0, now));
        purgeStale(now);
        synchronized (bucket) {
            long elapsed = now - bucket.lastRefillNanos;
            bucket.tokens = Math.min(bucket.capacity,
                bucket.tokens + elapsed / 1_000_000_000.0 * bucket.refillPerSecond);
            bucket.lastRefillNanos = now;
            bucket.lastSeenNanos = now;
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return new Decision(true, 0);
            }
            double missing = 1.0 - bucket.tokens;
            long retry = (long) Math.ceil(missing / bucket.refillPerSecond);
            return new Decision(false, Math.max(1, retry));
        }
    }

    private void purgeStale(long now) {
        if (buckets.size() <= MAX_BUCKETS) {
            return;
        }
        buckets.entrySet().removeIf(entry ->
            now - entry.getValue().lastSeenNanos > STALE_AFTER_NANOS);
    }

    private record Decision(boolean allowed, long retryAfterSeconds) {
    }

    private static final class Bucket {
        private final double capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastRefillNanos;
        private volatile long lastSeenNanos;

        private Bucket(double capacity, double refillPerSecond, long now) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
            this.tokens = capacity;
            this.lastRefillNanos = now;
            this.lastSeenNanos = now;
        }
    }
}
