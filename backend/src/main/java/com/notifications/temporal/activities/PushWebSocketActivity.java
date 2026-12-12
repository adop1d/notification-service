package com.notifications.temporal.activities;

import com.notifications.delivery.DeliveryBus;
import com.notifications.delivery.DeliveryEvent;
import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.persistence.NotificationRepository;

import java.time.Duration;
import java.time.Instant;

import java.util.Optional;
import java.util.UUID;

/**
 * Publishes the minimal delivery event and waits for the WebSocket consumer to
 * decide the row. The consumer owns the frame write and the delivered
 * transition; this activity only polls the terminal state.
 */
public class PushWebSocketActivity implements PushWebSocketActivityIntf {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration DEFAULT_POLL = Duration.ofMillis(100);

    private final DeliveryBus bus;
    private final NotificationRepository repository;
    private final Duration timeout;
    private final Duration pollInterval;
    private final StructuredLogger log = new StructuredLogger("notification-push");

    public PushWebSocketActivity(DeliveryBus bus, NotificationRepository repository) {
        this(bus, repository, DEFAULT_TIMEOUT, DEFAULT_POLL);
    }

    public PushWebSocketActivity(DeliveryBus bus, NotificationRepository repository,
                                 Duration timeout, Duration pollInterval) {
        this.bus = bus;
        this.repository = repository;
        this.timeout = timeout;
        this.pollInterval = pollInterval;
    }

    @Override
    public boolean pushNotification(String notificationId, String userId, String title,
                                    String body, String scheduledAt, String deliveredAt) {
        UUID id = UUID.fromString(notificationId);
        try {
            Optional<NotificationRepository.NotificationRow> initial =
                await(repository.findById(id));
            if (initial.isEmpty() || !"sending".equals(initial.get().status())) {
                return false;
            }

            await(bus.publish(new DeliveryEvent(id, initial.get().attempts())));

            long deadline = System.nanoTime() + timeout.toNanos();
            while (System.nanoTime() < deadline) {
                Optional<NotificationRepository.NotificationRow> row =
                    await(repository.findById(id));
                if (row.isEmpty()) {
                    return false;
                }
                String status = row.get().status();
                if ("delivered".equals(status)) {
                    log.info("delivered", "notificationId", notificationId);
                    return true;
                }
                if ("cancelled".equals(status) || "failed".equals(status)) {
                    return false;
                }
                Thread.sleep(pollInterval.toMillis());
            }
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.error("push_failed", e, "notificationId", notificationId);
            return false;
        }
    }

    private static <T> T await(io.vertx.core.Future<T> future) {
        return future.toCompletionStage().toCompletableFuture().join();
    }
}
