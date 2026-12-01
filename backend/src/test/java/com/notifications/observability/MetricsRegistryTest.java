package com.notifications.observability;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T004: The delivery latency metric must render as a Prometheus histogram so
 * the dashboard p95 query (histogram_quantile over _bucket) is computable.
 */
class MetricsRegistryTest {

    @Test
    void rendersDeliveryLatencyAsHistogram() {
        MetricsRegistry registry = new MetricsRegistry();
        registry.recordDeliveryLatencyMillis(1700);

        String text = registry.render();

        assertTrue(text.contains("# TYPE notification_delivery_latency_seconds histogram"),
            "must declare a histogram type");
        assertFalse(text.contains("# TYPE notification_delivery_latency_seconds summary"),
            "must not render a summary");

        for (String bound : new String[]{"0.1", "0.25", "0.5", "1", "2", "5", "10", "30"}) {
            assertTrue(text.contains(
                    "notification_delivery_latency_seconds_bucket{le=\"" + bound + "\"} "),
                "missing bucket le=" + bound);
        }
        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"+Inf\"} 1"),
            "+Inf bucket must equal the observation count");
        assertTrue(text.contains("notification_delivery_latency_seconds_count 1"),
            "must render _count");
        assertTrue(text.contains("notification_delivery_latency_seconds_sum 1.7"),
            "must render _sum in seconds");
    }

    @Test
    void bucketsAreCumulative() {
        MetricsRegistry registry = new MetricsRegistry();
        registry.recordDeliveryLatencyMillis(50);   // 0.05s -> only +Inf
        registry.recordDeliveryLatencyMillis(300);  // 0.3s  -> 0.5 and above
        registry.recordDeliveryLatencyMillis(1500); // 1.5s  -> 2 and above

        String text = registry.render();

        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"0.1\"} 1"));
        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"0.25\"} 1"));
        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"0.5\"} 2"));
        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"1\"} 2"));
        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"2\"} 3"));
        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"+Inf\"} 3"));
        assertTrue(text.contains("notification_delivery_latency_seconds_count 3"));
    }

    @Test
    void negativeObservationsAreClampedToZero() {
        MetricsRegistry registry = new MetricsRegistry();
        registry.recordDeliveryLatencyMillis(-500);

        String text = registry.render();

        assertTrue(text.contains("notification_delivery_latency_seconds_bucket{le=\"0.1\"} 1"),
            "a negative observation lands in the smallest bucket");
        assertTrue(text.contains("notification_delivery_latency_seconds_sum 0"),
            "negative latency contributes zero to the sum");
    }
}
