package com.notifications.temporal.activities;

import com.notifications.concurrency.NotificationLockRegistry;
import com.notifications.observability.MetricsRegistry;
import com.notifications.persistence.NotificationRepository;
import com.notifications.temporal.activities.PushWebSocketActivity.PushCallback;
import io.vertx.core.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit test for PushWebSocketActivity.
 */
class PushWebSocketActivityTest {

    @Test
    @DisplayName("Pushes notification via callback with serialized payload")
    void pushesToConnectedSession() {
        List<String> pushed = new ArrayList<>();
        PushCallback push = (userId, message) -> {
            pushed.add(message);
            return Future.succeededFuture(true);
        };
        PushWebSocketActivity activity = new PushWebSocketActivity(push);

        String id = "11111111-1111-1111-1111-111111111111";
        boolean written = activity.pushNotification(id, "user-1", "Test Title", "Test Body",
            "2026-12-01T09:59:00Z", "2026-12-01T10:00:00Z");

        assertTrue(written);
        assertEquals(1, pushed.size());
        assertTrue(pushed.get(0).contains("Test Title"));
        assertTrue(pushed.get(0).contains("user-1"));
        assertTrue(pushed.get(0).contains("Test Body"));
        assertTrue(pushed.get(0).contains(id));
        assertTrue(pushed.get(0).contains("2026-12-01T09:59:00Z"));
    }

    @Test
    @DisplayName("Returns false when the write fails")
    void returnsFalseWhenWriteFails() {
        PushCallback push = (userId, message) -> Future.succeededFuture(false);
        PushWebSocketActivity activity = new PushWebSocketActivity(push);

        assertFalse(activity.pushNotification(
            "11111111-1111-1111-1111-111111111111", "user-1", "T", "B", null, null));
    }

    @Test
    @DisplayName("Does not throw when no push callback is set")
    void doesNotThrowWhenNoCallback() {
        PushWebSocketActivity activity = new PushWebSocketActivity(null);

        assertFalse(activity.pushNotification(
            "11111111-1111-1111-1111-111111111111", "user-1", "Test Title", "Test Body",
            "2026-12-01T10:00:00Z", "2026-12-01T10:00:00Z"));
    }

    @Test
    @DisplayName("Increments delivered counter and records latency on success")
    void incrementsDeliveredCounter() {
        StubRepository repository = new StubRepository();
        PushWebSocketActivity activity = new PushWebSocketActivity(
            (userId, message) -> Future.succeededFuture(true), repository,
            new NotificationLockRegistry());

        long deliveredBefore = metricValue("delivered");
        long latencyBefore = latencyCount();

        String id = UUID.randomUUID().toString();
        boolean written = activity.pushNotification(id, "user-1", "T", "B",
            "2026-12-01T09:59:00Z", "2026-12-01T10:00:00Z");

        assertTrue(written);
        assertTrue(repository.persisted, "row is persisted as delivered");
        assertEquals(deliveredBefore + 1, metricValue("delivered"));
        assertEquals(latencyBefore + 1, latencyCount());
    }

    @Test
    @DisplayName("Does not increment delivered counter when the write fails")
    void doesNotIncrementWhenWriteFails() {
        StubRepository repository = new StubRepository();
        PushWebSocketActivity activity = new PushWebSocketActivity(
            (userId, message) -> Future.succeededFuture(false), repository,
            new NotificationLockRegistry());

        long before = metricValue("delivered");
        assertFalse(activity.pushNotification(UUID.randomUUID().toString(), "user-1", "T", "B",
            "2026-12-01T10:00:00Z", "2026-12-01T10:00:00Z"));
        assertEquals(before, metricValue("delivered"));
    }

    private static long metricValue(String status) {
        String needle = "notifications_total{status=\"" + status + "\"} ";
        for (String line : MetricsRegistry.instance().render().split("\n")) {
            if (line.startsWith(needle)) {
                return Long.parseLong(line.substring(needle.length()).trim());
            }
        }
        return 0;
    }

    private static long latencyCount() {
        String needle = "notification_delivery_latency_seconds_count ";
        for (String line : MetricsRegistry.instance().render().split("\n")) {
            if (line.startsWith(needle)) {
                return Long.parseLong(line.substring(needle.length()).trim());
            }
        }
        return 0;
    }

    private static class StubRepository extends NotificationRepository {
        boolean persisted;

        StubRepository() {
            super("jdbc:postgresql://localhost:5432/notifications", "notifications", "notifications");
        }

        @Override
        public Future<Optional<NotificationRow>> findById(UUID id) {
            return Future.succeededFuture(Optional.of(new NotificationRow(
                id, "user-1", "T", "B", Instant.parse("2026-12-01T10:00:00Z"), "sending",
                "websocket", 1, 5, Instant.parse("2026-12-01T09:00:00Z"), null, null,
                "notification-" + id)));
        }

        @Override
        public Future<Void> persistDelivery(UUID id, String status, Instant deliveredAt,
                                            String errorMessage) {
            persisted = true;
            return Future.succeededFuture();
        }
    }
}
