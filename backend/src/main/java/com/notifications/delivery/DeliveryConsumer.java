package com.notifications.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.observability.Telemetry;
import com.notifications.persistence.NotificationRepository;
import com.notifications.websocket.WebSocketSessionManager;

import io.opentelemetry.api.trace.Span;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.http.ServerWebSocket;

import java.time.Instant;

/**
 * Per-replica delivery consumer: loads the event's row, writes the frame only
 * when this replica owns the user's socket, and marks the row delivered under
 * the repository row lock so cancellation keeps precedence.
 */
public final class DeliveryConsumer {

    private final NotificationRepository repository;
    private final WebSocketSessionManager sessions;
    private final DeliveryBus bus;
    private final String topic;
    private final ObjectMapper mapper = new ObjectMapper();
    private final StructuredLogger log = new StructuredLogger("delivery");
    private final MetricsRegistry metrics = MetricsRegistry.instance();

    public DeliveryConsumer(NotificationRepository repository,
                            WebSocketSessionManager sessions,
                            DeliveryBus bus,
                            String topic) {
        this.repository = repository;
        this.sessions = sessions;
        this.bus = bus;
        this.topic = topic;
    }

    public Future<Void> start() {
        return bus.subscribe(this::deliver);
    }

    private Future<Void> deliver(DeliveryEvent event) {
        Telemetry telemetry = Telemetry.current();
        Span consumeSpan = telemetry != null && telemetry.enabled()
            ? telemetry.startPubSubConsumeSpan(topic, event.notificationId(), event.attempt())
            : null;
        long started = System.nanoTime();

        return repository.findById(event.notificationId())
            .compose(optional -> {
                if (optional.isEmpty()) {
                    return skipped(consumeSpan, "missing");
                }
                NotificationRepository.NotificationRow row = optional.get();
                if (!"sending".equals(row.status())) {
                    return skipped(consumeSpan, "not_sending");
                }
                ServerWebSocket socket = sessions.getSession(row.userId());
                if (socket == null) {
                    // Another replica owns the socket, or the user is offline.
                    return skipped(consumeSpan, "no_local_session");
                }
                Instant deliveredAt = Instant.now();
                return repository.deliver(row.id(), deliveredAt).compose(delivered -> {
                    if (!delivered) {
                        return skipped(consumeSpan, "cancel_or_failure_won");
                    }
                    Span deliverySpan = telemetry != null && telemetry.enabled()
                        ? telemetry.startWebSocketDeliverySpan(row.id()) : null;
                    Promise<Void> written = Promise.promise();
                    socket.writeTextMessage(frame(row, deliveredAt), ar -> {
                        if (ar.succeeded()) {
                            written.complete();
                        } else {
                            written.fail(ar.cause());
                        }
                    });
                    return written.future().onComplete(ar -> {
                        if (ar.succeeded()) {
                            metrics.incrementNotifications("delivered", row.channel());
                            metrics.recordDeliveryLatencyMillis(
                                (System.nanoTime() - started) / 1_000_000);
                            log.info("delivered", "notificationId", row.id(),
                                "delivery.attempt", event.attempt());
                            if (deliverySpan != null) {
                                deliverySpan.setAttribute("websocket.outcome", "sent").end();
                            }
                        } else {
                            log.error("delivery_write_failed", ar.cause(),
                                "notificationId", row.id());
                            if (deliverySpan != null) {
                                deliverySpan.setAttribute("websocket.outcome", "failed").end();
                            }
                        }
                        if (consumeSpan != null) {
                            consumeSpan.setAttribute("delivery.outcome",
                                ar.succeeded() ? "delivered" : "write_failed").end();
                        }
                    });
                });
            });
    }

    private Future<Void> skipped(Span consumeSpan, String outcome) {
        if (consumeSpan != null) {
            consumeSpan.setAttribute("delivery.outcome", outcome).end();
        }
        return Future.succeededFuture();
    }

    private String frame(NotificationRepository.NotificationRow row, Instant deliveredAt) {
        ObjectNode n = mapper.createObjectNode();
        n.put("id", row.id().toString());
        n.put("userId", row.userId());
        n.put("title", row.title());
        n.put("body", row.body());
        n.put("scheduledAt", row.scheduledAt() != null ? row.scheduledAt().toString() : null);
        n.put("status", "delivered");
        n.put("channel", row.channel());
        n.put("attempts", row.attempts());
        n.put("maxAttempts", row.maxAttempts());
        n.put("createdAt", row.createdAt() != null ? row.createdAt().toString() : null);
        n.put("deliveredAt", deliveredAt.toString());
        n.putNull("errorMessage");
        n.put("temporalWorkflowId", row.temporalWorkflowId());
        return n.toString();
    }
}
