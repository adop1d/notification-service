package com.notifications.delivery;

import com.notifications.persistence.NotificationRepository;
import com.notifications.websocket.WebSocketSessionManager;

import io.vertx.core.Future;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryConsumerTest {

    @Test
    void writesFrameAndMarksDeliveredWhenSessionIsLocal() throws Exception {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        WebSocketSessionManager sessions = new WebSocketSessionManager();
        AtomicReference<String> frame = new AtomicReference<>();
        sessions.register("user-1", socket(frame));

        LocalDeliveryBus bus = new LocalDeliveryBus();
        new DeliveryConsumer(repository, sessions, bus, "ws-delivery-test").start()
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        bus.publish(new DeliveryEvent(id, 1))
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);

        assertTrue(repository.delivered);
        assertTrue(frame.get().contains("\"id\":\"" + id + "\""));
        assertTrue(frame.get().contains("\"status\":\"delivered\""));
    }

    @Test
    void doesNotWriteOrDeliverWithoutLocalSession() throws Exception {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        WebSocketSessionManager sessions = new WebSocketSessionManager();
        AtomicReference<String> frame = new AtomicReference<>();

        LocalDeliveryBus bus = new LocalDeliveryBus();
        new DeliveryConsumer(repository, sessions, bus, "ws-delivery-test").start()
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        bus.publish(new DeliveryEvent(id, 1))
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);

        assertFalse(repository.delivered);
        assertNull(frame.get());
    }

    @Test
    void cancellationWinsOverLateDelivery() throws Exception {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "cancelled"));
        WebSocketSessionManager sessions = new WebSocketSessionManager();
        AtomicReference<String> frame = new AtomicReference<>();
        sessions.register("user-1", socket(frame));

        LocalDeliveryBus bus = new LocalDeliveryBus();
        new DeliveryConsumer(repository, sessions, bus, "ws-delivery-test").start()
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        bus.publish(new DeliveryEvent(id, 1))
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);

        assertFalse(repository.delivered);
        assertNull(frame.get());
    }

    private static io.vertx.core.http.ServerWebSocket socket(AtomicReference<String> frame) {
        return (io.vertx.core.http.ServerWebSocket) Proxy.newProxyInstance(
            DeliveryConsumerTest.class.getClassLoader(),
            new Class<?>[]{io.vertx.core.http.ServerWebSocket.class},
            (proxy, method, args) -> {
                if ("writeTextMessage".equals(method.getName()) && args != null
                    && args.length == 2) {
                    frame.set((String) args[0]);
                    @SuppressWarnings("unchecked")
                    io.vertx.core.Handler<io.vertx.core.AsyncResult<Void>> handler =
                        (io.vertx.core.Handler<io.vertx.core.AsyncResult<Void>>) args[1];
                    handler.handle(Future.succeededFuture());
                    return null;
                }
                if (method.getReturnType() == boolean.class) {
                    return false;
                }
                return null;
            });
    }

    private static NotificationRepository.NotificationRow row(UUID id, String status) {
        return new NotificationRepository.NotificationRow(
            id, "user-1", "Title", "Body", Instant.now(), status, "websocket",
            1, 5, Instant.now(), null, null, "notification-" + id);
    }

    private static final class StubRepository extends NotificationRepository {
        private NotificationRepository.NotificationRow current;
        boolean delivered;

        StubRepository(NotificationRepository.NotificationRow row) {
            super(null);
            this.current = row;
        }

        @Override
        public Future<Optional<NotificationRow>> findById(UUID id) {
            return Future.succeededFuture(Optional.ofNullable(current));
        }

        @Override
        public Future<Boolean> deliver(UUID id, Instant deliveredAt) {
            if (!"sending".equals(current.status())) {
                return Future.succeededFuture(false);
            }
            current = new NotificationRepository.NotificationRow(
                current.id(), current.userId(), current.title(), current.body(),
                current.scheduledAt(), "delivered", current.channel(), current.attempts(),
                current.maxAttempts(), current.createdAt(), deliveredAt, null,
                current.temporalWorkflowId());
            delivered = true;
            return Future.succeededFuture(true);
        }
    }
}
