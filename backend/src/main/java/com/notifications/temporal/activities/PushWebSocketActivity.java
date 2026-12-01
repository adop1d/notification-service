package com.notifications.temporal.activities;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.notifications.concurrency.NotificationLockRegistry;
import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.persistence.NotificationRepository;

import io.vertx.core.Future;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Pushes a notification to a connected WebSocket client session and marks the
 * row delivered under the per-notification lock. The lock makes cancel and the
 * push write mutually exclusive: cancel wins before the write, delivered wins
 * after it.
 */
public class PushWebSocketActivity implements PushWebSocketActivityIntf {

    private final PushCallback push;
    private final NotificationRepository repository;
    private final NotificationLockRegistry locks;
    private final ObjectMapper mapper = new ObjectMapper();
    private final StructuredLogger log = new StructuredLogger("notification-push");

    @FunctionalInterface
    public interface PushCallback {
        Future<Boolean> push(String userId, String message);
    }

    public PushWebSocketActivity(PushCallback push) {
        this(push, null, null);
    }

    public PushWebSocketActivity(PushCallback push, NotificationRepository repository,
                                 NotificationLockRegistry locks) {
        this.push = push;
        this.repository = repository;
        this.locks = locks;
    }

    @Override
    public boolean pushNotification(String notificationId, String userId, String title,
                                    String body, String scheduledAt, String deliveredAt) {
        UUID id = UUID.fromString(notificationId);
        ReentrantLock lock = locks != null ? locks.lock(id) : null;
        try {
            if (repository != null) {
                Optional<NotificationRepository.NotificationRow> row =
                    repository.findById(id).toCompletionStage().toCompletableFuture().join();
                if (row.isEmpty() || !"sending".equals(row.get().status())) {
                    return false;
                }
            }
            if (push == null) {
                log.warn("push_skipped_no_callback", "notificationId", notificationId,
                    "userId", userId);
                return false;
            }
            String payload = payload(notificationId, userId, title, body, scheduledAt, deliveredAt);
            boolean written = push.push(userId, payload)
                .toCompletionStage().toCompletableFuture().join();
            if (!written) {
                return false;
            }
            if (repository != null) {
                repository.persistDelivery(id, "delivered", Instant.now(), null)
                    .toCompletionStage().toCompletableFuture().join();
                MetricsRegistry.instance().incrementNotifications("delivered");
                recordDeliveryLatency(scheduledAt, deliveredAt);
            }
            log.info("delivered", "notificationId", notificationId, "userId", userId);
            return true;
        } catch (Exception e) {
            log.error("push_failed", e, "notificationId", notificationId, "userId", userId);
            return false;
        } finally {
            if (lock != null) {
                locks.unlock(id);
            }
        }
    }

    private void recordDeliveryLatency(String scheduledAt, String deliveredAt) {
        try {
            long millis = Duration.between(
                Instant.parse(scheduledAt), Instant.parse(deliveredAt)).toMillis();
            MetricsRegistry.instance().recordDeliveryLatencyMillis(millis);
        } catch (RuntimeException ignored) {
            // Missing or malformed timestamps must never fail a successful delivery.
        }
    }

    private String payload(String notificationId, String userId, String title, String body,
                           String scheduledAt, String deliveredAt) throws Exception {
        ObjectNode n = mapper.createObjectNode();
        n.put("id", notificationId);
        n.put("userId", userId);
        n.put("title", title);
        n.put("body", body);
        n.put("scheduledAt", scheduledAt);
        n.put("deliveredAt", deliveredAt);
        return mapper.writeValueAsString(n);
    }
}
