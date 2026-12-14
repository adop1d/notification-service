package com.notifications.observability;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class MetricsContractTest {

    private static final Pattern SERIES = Pattern.compile("^([a-zA-Z_:][a-zA-Z0-9_:]*)(\\{[^}]*})? .+");
    private static final Pattern BUCKET = Pattern.compile(
        "notification_delivery_latency_seconds_bucket\\{le=\"([^\"]+)\"} \\d+");

    @Test
    void singletonAndRenderedContractStayFrozen() {
        assertSame(MetricsRegistry.instance(), MetricsRegistry.instance());

        MetricsRegistry metrics = new MetricsRegistry();
        metrics.incrementNotifications("scheduled");
        metrics.incrementNotifications("delivered", "websocket");
        metrics.recordDeliveryLatencyMillis(100);
        metrics.setActiveWebSocketConnections(3);
        metrics.recordEventLoopLagMillis(12);
        metrics.incrementExternalDelivery("email", "resend", "succeeded", null);
        metrics.incrementDestinationInvalid("webpush", "unregistered");
        metrics.recordExternalDeliveryLatencyMillis("email", "resend", 250);

        String rendered = metrics.render();
        String again = metrics.render();
        assertEquals(rendered, again);

        assertTrue(rendered.contains("notifications_total{status=\"scheduled\"} 1"));
        assertTrue(rendered.contains("notifications_total{status=\"delivered\"} 1"));
        assertTrue(rendered.contains("websocket_connections_active 3"));
        assertTrue(rendered.contains("event_loop_lag_seconds 0.012"));
        assertTrue(rendered.contains(
            "notification_external_delivery_total{channel=\"email\",provider=\"resend\",outcome=\"succeeded\",error_code=\"none\"} 1"));
        assertTrue(rendered.contains(
            "notification_destination_invalid_total{channel=\"webpush\",reason=\"unregistered\"} 1"));
        assertTrue(rendered.contains(
            "notification_external_delivery_latency_seconds_count{channel=\"email\",provider=\"resend\"} 1"));
        assertFalse(rendered.contains("notifications_total{channel="));

        List<String> buckets = new ArrayList<>();
        Matcher matcher = BUCKET.matcher(rendered);
        while (matcher.find()) {
            buckets.add(matcher.group(1));
        }
        assertEquals(List.of("0.1", "0.25", "0.5", "1", "2", "5", "10", "30", "+Inf"), buckets);
        assertTrue(rendered.contains("notification_delivery_latency_seconds_count 1"));
        assertTrue(rendered.contains("notification_delivery_latency_seconds_sum 0.1"));

        Set<String> unique = new HashSet<>();
        for (String line : rendered.split("\\R")) {
            if (line.isBlank() || line.startsWith("#")) continue;
            Matcher series = SERIES.matcher(line);
            assertTrue(series.matches(), line);
            assertTrue(unique.add(series.group(1) + (series.group(2) == null ? "" : series.group(2))),
                "duplicate series: " + line);
        }
        assertTrue(unique.stream().anyMatch(s -> s.startsWith("notifications_total")));
        assertTrue(unique.stream().anyMatch(s -> s.startsWith("websocket_connections_active")));
        assertTrue(unique.stream().anyMatch(s -> s.startsWith("notification_delivery_latency_seconds")));
        assertTrue(unique.stream().anyMatch(s -> s.startsWith("event_loop_lag_seconds")));
    }
}
