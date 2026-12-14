package com.notifications.temporal.activities;

import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.persistence.NotificationRepository;
import java.time.Instant;
import java.util.UUID;

/**
 * Persists the delivery outcome (delivered/failed/sending) to PostgreSQL
 * with delivered_at timestamp and optional error_message via NotificationRepository.
 * <p>
 * Blocks on the repository Future because Temporal activity results must be
 * serializable; io.vertx.core.Future is not.
 */
public class PersistDeliveryActivity implements PersistDeliveryActivityIntf {

    private final NotificationRepository repository;
    private final StructuredLogger log = new StructuredLogger("notification-persist");

    public PersistDeliveryActivity(NotificationRepository repository) {
        this.repository = repository;
    }

    @Override
    public void markSending(String notificationId) {
        if (repository == null) {
            return;
        }
        repository.markSending(UUID.fromString(notificationId))
            .toCompletionStage()
            .toCompletableFuture()
            .join();
        MetricsRegistry.instance().incrementNotifications("sending");
        log.info("sending", "notificationId", notificationId);
    }

    @Override
    public void persistDelivery(String notificationId, String status,
                                String deliveredAt, String errorMessage) {
        if (repository == null) {
            log.warn("persist_skipped_no_repository", "notificationId", notificationId);
            return;
        }
        UUID id = UUID.fromString(notificationId);
        Instant deliveredInstant = deliveredAt != null ? Instant.parse(deliveredAt) : null;
        repository.persistDelivery(id, status, deliveredInstant, errorMessage)
            .toCompletionStage()
            .toCompletableFuture()
            .join();
        if ("failed".equals(status) || "undelivered".equals(status) || "cancelled".equals(status)) {
            MetricsRegistry.instance().incrementNotifications(status);
        }
        log.info(status, "notificationId", notificationId, "error", errorMessage);
    }

    @Override
    public void persistExternalDelivered(String notificationId, String providerMessageId) {
        if (repository == null) {
            return;
        }
        boolean written = repository.markExternalDelivered(
                UUID.fromString(notificationId), providerMessageId)
            .toCompletionStage().toCompletableFuture().join();
        if (written) {
            MetricsRegistry.instance().incrementNotifications("delivered");
        }
        log.info("external_delivered", "notificationId", notificationId);
    }

    @Override
    public void persistExternalFailed(String notificationId, String errorCode,
                                      String errorMessage) {
        if (repository == null) {
            return;
        }
        boolean written = repository.markExternalFailed(
                UUID.fromString(notificationId), errorCode, errorMessage)
            .toCompletionStage().toCompletableFuture().join();
        if (written) {
            MetricsRegistry.instance().incrementNotifications("failed");
        }
        log.info("external_failed", "notificationId", notificationId,
            "errorCode", errorCode);
    }
}
