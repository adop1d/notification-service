package com.notifications.temporal.activities;

import com.notifications.persistence.NotificationRepository;
import io.vertx.core.Future;
import java.time.Instant;
import java.util.UUID;

/**
 * Persists the delivery outcome (delivered/failed/sending) to PostgreSQL
 * with delivered_at timestamp and optional error_message via NotificationRepository.
 */
public class PersistDeliveryActivity implements PersistDeliveryActivityIntf {

    private final NotificationRepository repository;

    public PersistDeliveryActivity(NotificationRepository repository) {
        this.repository = repository;
    }

    public Future<Void> persistDelivery(String notificationId, String status,
                                        String deliveredAt, String errorMessage) {
        if (repository == null) {
            System.out.println("No repository available; skipping persist for " + notificationId);
            return Future.succeededFuture();
        }
        UUID id = UUID.fromString(notificationId);
        Instant deliveredInstant = deliveredAt != null ? Instant.parse(deliveredAt) : null;
        return repository.persistDelivery(id, status, deliveredInstant, errorMessage);
    }
}
