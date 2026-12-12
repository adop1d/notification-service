package com.notifications.temporal.activities;

import com.notifications.delivery.DeliveryBus;
import com.notifications.delivery.DeliveryEvent;
import com.notifications.observability.MetricsRegistry;
import com.notifications.persistence.NotificationRepository;
import io.vertx.core.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class PushWebSocketActivityTest {

    private static final Duration TIMEOUT = Duration.ofMillis(500);
    private static final Duration POLL = Duration.ofMillis(5);

    @Test
    @DisplayName("Publishes a minimal event and waits for the consumer to mark it delivered")
    void publishesThenPollsUntilDelivered() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        StubBus bus = new StubBus(event -> {
            repository.row.set(row(id, "delivered"));
            return Future.succeededFuture();
        });

        boolean written = activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", "2026-12-01T09:59:00Z",
            "2026-12-01T10:00:00Z");

        assertTrue(written);
        assertEquals(List.of(id), bus.published);
        assertEquals(1, bus.attempts.get(0));
    }

    @Test
    @DisplayName("Returns false when the row is cancelled after publish")
    void cancelledAfterPublishReturnsFalse() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        StubBus bus = new StubBus(event -> {
            repository.row.set(row(id, "cancelled"));
            return Future.succeededFuture();
        });

        assertFalse(activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", null, null));
        assertEquals(1, bus.published.size());
    }

    @Test
    @DisplayName("Returns false when the row fails after publish")
    void failedAfterPublishReturnsFalse() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        StubBus bus = new StubBus(event -> {
            repository.row.set(row(id, "failed"));
            return Future.succeededFuture();
        });

        assertFalse(activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", null, null));
    }

    @Test
    @DisplayName("Times out without a terminal status")
    void timeoutReturnsFalse() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        StubBus bus = new StubBus(event -> Future.succeededFuture());

        assertFalse(activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", null, null));
    }

    @Test
    @DisplayName("Does not publish for a missing row")
    void missingRowDoesNotPublish() {
        StubRepository repository = new StubRepository(null);
        StubBus bus = new StubBus(event -> Future.succeededFuture());

        assertFalse(activity(bus, repository).pushNotification(
            UUID.randomUUID().toString(), "user-1", "T", "B", null, null));
        assertTrue(bus.published.isEmpty());
    }

    @Test
    @DisplayName("Does not publish when the row is not sending")
    void nonSendingRowDoesNotPublish() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "scheduled"));
        StubBus bus = new StubBus(event -> Future.succeededFuture());

        assertFalse(activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", null, null));
        assertTrue(bus.published.isEmpty());
    }

    @Test
    @DisplayName("A duplicate invocation after delivery does not publish again")
    void duplicateAfterDeliveredDoesNotPublish() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "delivered"));
        StubBus bus = new StubBus(event -> Future.succeededFuture());

        assertFalse(activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", null, null));
        assertTrue(bus.published.isEmpty());
    }

    @Test
    @DisplayName("Does not increment delivered metrics; the consumer owns the frame write")
    void doesNotIncrementDeliveredMetric() {
        UUID id = UUID.randomUUID();
        StubRepository repository = new StubRepository(row(id, "sending"));
        StubBus bus = new StubBus(event -> {
            repository.row.set(row(id, "delivered"));
            return Future.succeededFuture();
        });
        long before = metricValue("delivered");

        assertTrue(activity(bus, repository).pushNotification(
            id.toString(), "user-1", "T", "B", "2026-12-01T09:59:00Z",
            "2026-12-01T10:00:00Z"));
        assertEquals(before, metricValue("delivered"));
    }

    private static PushWebSocketActivity activity(DeliveryBus bus,
                                                  NotificationRepository repository) {
        return new PushWebSocketActivity(bus, repository, TIMEOUT, POLL);
    }

    private static NotificationRepository.NotificationRow row(UUID id, String status) {
        return new NotificationRepository.NotificationRow(
            id, "user-1", "T", "B", Instant.parse("2026-12-01T10:00:00Z"), status,
            "websocket", 1, 5, Instant.parse("2026-12-01T09:00:00Z"), null, null,
            "notification-" + id);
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

    private static final class StubRepository extends NotificationRepository {
        final AtomicReference<NotificationRow> row;

        StubRepository(NotificationRow row) {
            super(null);
            this.row = new AtomicReference<>(row);
        }

        @Override
        public Future<Optional<NotificationRow>> findById(UUID id) {
            return Future.succeededFuture(Optional.ofNullable(row.get()));
        }
    }

    private static final class StubBus implements DeliveryBus {
        final List<UUID> published = new ArrayList<>();
        final List<Integer> attempts = new ArrayList<>();
        private final Function<DeliveryEvent, Future<Void>> onPublish;

        StubBus(Function<DeliveryEvent, Future<Void>> onPublish) {
            this.onPublish = onPublish;
        }

        @Override
        public Future<Void> publish(DeliveryEvent event) {
            published.add(event.notificationId());
            attempts.add(event.attempt());
            return onPublish.apply(event);
        }

        @Override
        public Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler) {
            return Future.succeededFuture();
        }

        @Override
        public Future<Void> close() {
            return Future.succeededFuture();
        }
    }
}
