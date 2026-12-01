package com.notifications.observability;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * T040: Prometheus metrics — notifications by status, delivery latency,
 * active WebSocket connections, event loop lag.
 * Exposes a text-format metrics endpoint compatible with Prometheus scraping.
 */
public class MetricsRegistry {

    private final ConcurrentMap<String, LongAdder> notificationsByStatus = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, LongAdder> notificationsByChannel = new ConcurrentHashMap<>();
    private final LongAdder deliveryLatencySum = new LongAdder();
    private final LongAdder deliveryLatencyCount = new LongAdder();
    private static final double[] LATENCY_BUCKETS =
        {0.1, 0.25, 0.5, 1, 2, 5, 10, 30};
    private final LongAdder[] deliveryLatencyBuckets = new LongAdder[LATENCY_BUCKETS.length];
    private final LongAdder activeWebSocketConnections = new LongAdder();
    private final LongAdder eventLoopLagSamples = new LongAdder();
    private final LongAdder eventLoopLagSum = new LongAdder();

    private static final MetricsRegistry INSTANCE = new MetricsRegistry();

    public MetricsRegistry() {
        for (int i = 0; i < deliveryLatencyBuckets.length; i++) {
            deliveryLatencyBuckets[i] = new LongAdder();
        }
    }

    public static MetricsRegistry instance() {
        return INSTANCE;
    }

    public void incrementNotifications(String status) {
        notificationsByStatus.computeIfAbsent(status, k -> new LongAdder()).increment();
    }

    public void incrementNotifications(String status, String channel) {
        incrementNotifications(status);
        notificationsByChannel.computeIfAbsent(channel, k -> new LongAdder()).increment();
    }

    public void recordDeliveryLatencyMillis(long millis) {
        long clamped = Math.max(0, millis);
        double seconds = clamped / 1000.0;
        deliveryLatencySum.add(clamped);
        deliveryLatencyCount.increment();
        for (int i = 0; i < LATENCY_BUCKETS.length; i++) {
            if (seconds <= LATENCY_BUCKETS[i]) {
                deliveryLatencyBuckets[i].increment();
            }
        }
    }

    public void setActiveWebSocketConnections(int count) {
        // LongAdder has no set; reset via delta approximation: track last known count
        activeWebSocketConnections.reset();
        activeWebSocketConnections.add(count);
    }

    public void incrementActiveWebSocketConnections() {
        activeWebSocketConnections.increment();
    }

    public void decrementActiveWebSocketConnections() {
        activeWebSocketConnections.decrement();
    }

    public void recordEventLoopLagMillis(long millis) {
        eventLoopLagSamples.increment();
        eventLoopLagSum.add(millis);
    }

    public String render() {
        StringBuilder sb = new StringBuilder();
        sb.append("# HELP notifications_total Total notifications by status\n");
        sb.append("# TYPE notifications_total counter\n");
        notificationsByStatus.forEach((status, counter) ->
            sb.append("notifications_total{status=\"").append(status).append("\"}")
              .append(" ").append(counter.sum()).append("\n"));

        sb.append("# HELP websocket_connections_active Active WebSocket connections\n");
        sb.append("# TYPE websocket_connections_active gauge\n");
        sb.append("websocket_connections_active ").append(activeWebSocketConnections.sum()).append("\n");

        sb.append("# HELP notification_delivery_latency_seconds Delivery latency histogram seconds\n");
        sb.append("# TYPE notification_delivery_latency_seconds histogram\n");
        long count = deliveryLatencyCount.sum();
        long sum = deliveryLatencySum.sum();
        for (int i = 0; i < LATENCY_BUCKETS.length; i++) {
            sb.append("notification_delivery_latency_seconds_bucket{le=\"")
              .append(formatBound(LATENCY_BUCKETS[i])).append("\"} ")
              .append(deliveryLatencyBuckets[i].sum()).append("\n");
        }
        sb.append("notification_delivery_latency_seconds_bucket{le=\"+Inf\"} ")
          .append(count).append("\n");
        sb.append("notification_delivery_latency_seconds_count ").append(count).append("\n");
        sb.append("notification_delivery_latency_seconds_sum ").append((double) sum / 1000.0).append("\n");

        sb.append("# HELP event_loop_lag_seconds Event loop lag seconds\n");
        sb.append("# TYPE event_loop_lag_seconds gauge\n");
        long samples = eventLoopLagSamples.sum();
        if (samples > 0) {
            sb.append("event_loop_lag_seconds ")
              .append((double) eventLoopLagSum.sum() / samples / 1000.0).append("\n");
        } else {
            sb.append("event_loop_lag_seconds 0\n");
        }

        return sb.toString();
    }

    private static String formatBound(double bound) {
        return bound == Math.floor(bound)
            ? String.valueOf((long) bound)
            : String.valueOf(bound);
    }
}
