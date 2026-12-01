package com.notifications.temporal.activities;

import com.notifications.observability.MetricsRegistry;
import com.notifications.persistence.NotificationRepository;
import io.vertx.core.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T010: Unit test for PersistDeliveryActivity.
 * Verifies activity persists delivery record with status, delivered_at, error_message.
 */
class PersistDeliveryActivityTest {

    private static class TestNotificationRepository extends NotificationRepository {
        UUID lastId;
        String lastStatus;
        Instant lastDeliveredAt;
        String lastErrorMessage;
        UUID markedSendingId;
        boolean persistCalled = false;

        public TestNotificationRepository() {
            super("jdbc:postgresql://localhost:5432/notifications", "notifications", "notifications");
        }

        @Override
        public Future<Void> markSending(UUID id) {
            this.markedSendingId = id;
            return Future.succeededFuture();
        }

        @Override
        public Future<Void> persistDelivery(UUID id, String status, Instant deliveredAt, String errorMessage) {
            this.lastId = id;
            this.lastStatus = status;
            this.lastDeliveredAt = deliveredAt;
            this.lastErrorMessage = errorMessage;
            this.persistCalled = true;
            return Future.succeededFuture();
        }
    }

    @Test
    @DisplayName("Persists delivered status with delivered_at")
    void persistsDeliveredStatus() {
        TestNotificationRepository repo = new TestNotificationRepository();
        PersistDeliveryActivity activity = new PersistDeliveryActivity(repo);

        UUID notificationId = UUID.randomUUID();
        Instant deliveredAt = Instant.parse("2026-12-01T10:00:00Z");

        activity.persistDelivery(notificationId.toString(), "delivered", deliveredAt.toString(), null);

        assertTrue(repo.persistCalled, "persistDelivery should be called on repository");
        assertEquals(notificationId, repo.lastId, "Should persist correct notification id");
        assertEquals("delivered", repo.lastStatus, "Should persist delivered status");
        assertEquals(deliveredAt, repo.lastDeliveredAt, "Should persist delivered_at timestamp");
        assertNull(repo.lastErrorMessage, "Error message should be null for delivered");
    }

    @Test
    @DisplayName("Persists failed status with error message")
    void persistsFailedStatus() {
        TestNotificationRepository repo = new TestNotificationRepository();
        PersistDeliveryActivity activity = new PersistDeliveryActivity(repo);

        UUID notificationId = UUID.randomUUID();
        Instant failedAt = Instant.parse("2026-12-01T10:05:00Z");

        activity.persistDelivery(notificationId.toString(), "failed", failedAt.toString(), "max attempts exhausted");

        assertTrue(repo.persistCalled, "persistDelivery should be called on repository");
        assertEquals("failed", repo.lastStatus, "Should persist failed status");
        assertEquals(failedAt, repo.lastDeliveredAt, "Should persist delivered_at timestamp");
        assertEquals("max attempts exhausted", repo.lastErrorMessage, "Should persist error message");
    }

    @Test
    @DisplayName("Persists sending status with null delivered_at")
    void persistsSendingStatus() {
        TestNotificationRepository repo = new TestNotificationRepository();
        PersistDeliveryActivity activity = new PersistDeliveryActivity(repo);

        UUID notificationId = UUID.randomUUID();

        activity.persistDelivery(notificationId.toString(), "sending", null, null);

        assertTrue(repo.persistCalled, "persistDelivery should be called on repository");
        assertEquals("sending", repo.lastStatus, "Should persist sending status");
        assertNull(repo.lastDeliveredAt, "delivered_at should be null for sending");
    }

    @Test
    @DisplayName("Increments the sending counter when marking sending")
    void incrementsSendingCounter() {
        TestNotificationRepository repo = new TestNotificationRepository();
        PersistDeliveryActivity activity = new PersistDeliveryActivity(repo);

        long before = metricValue("sending");
        UUID id = UUID.randomUUID();
        activity.markSending(id.toString());

        assertEquals(id, repo.markedSendingId, "markSending should reach the repository");
        assertEquals(before + 1, metricValue("sending"));
    }

    @Test
    @DisplayName("Increments failed and cancelled counters, but not delivered")
    void incrementsTerminalCounters() {
        TestNotificationRepository repo = new TestNotificationRepository();
        PersistDeliveryActivity activity = new PersistDeliveryActivity(repo);

        long failedBefore = metricValue("failed");
        long cancelledBefore = metricValue("cancelled");
        long deliveredBefore = metricValue("delivered");

        activity.persistDelivery(UUID.randomUUID().toString(), "failed",
            Instant.parse("2026-12-01T10:05:00Z").toString(), "max attempts exhausted");
        activity.persistDelivery(UUID.randomUUID().toString(), "cancelled",
            Instant.parse("2026-12-01T10:06:00Z").toString(), null);
        activity.persistDelivery(UUID.randomUUID().toString(), "delivered",
            Instant.parse("2026-12-01T10:07:00Z").toString(), null);

        assertEquals(failedBefore + 1, metricValue("failed"));
        assertEquals(cancelledBefore + 1, metricValue("cancelled"));
        assertEquals(deliveredBefore, metricValue("delivered"),
            "delivered is counted by the push activity, not here");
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
}
