package com.notifications.delivery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.vertx.core.Future;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class PubSubDeliveryBusTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void startCreatesOnePerReplicaSubscriptionIdempotently() {
        FakeGateway gateway = new FakeGateway();
        PubSubDeliveryBus bus = new PubSubDeliveryBus(options(true, "pod-a"), gateway);

        await(bus.start());
        await(bus.start());

        assertEquals(List.of("ws-delivery-pod-a"), gateway.created);
        assertEquals("notification-delivery", gateway.lastTopic);
        assertEquals(30, gateway.lastAckDeadline);
        assertEquals(600, gateway.lastRetention);
        assertEquals(86400, gateway.lastTtl);
    }

    @Test
    void startFailsInRequiredCloudModeWhenSubscriptionCreationFails() {
        FakeGateway gateway = new FakeGateway();
        gateway.failEnsure = true;
        PubSubDeliveryBus bus = new PubSubDeliveryBus(options(true, "pod-a"), gateway);

        CompletableFuture<Void> start = bus.start().toCompletionStage().toCompletableFuture();

        assertTrue(start.isCompletedExceptionally());
    }

    @Test
    void publishSendsOnlyNotificationIdAndAttemptWithContractAttributes() throws Exception {
        FakeGateway gateway = new FakeGateway();
        PubSubDeliveryBus bus = new PubSubDeliveryBus(options(true, "pod-a"), gateway);
        await(bus.start());

        UUID id = UUID.randomUUID();
        await(bus.publish(new DeliveryEvent(id, 3)));

        JsonNode payload = MAPPER.readTree(gateway.lastPayload);
        assertEquals(2, payload.size());
        assertEquals(id.toString(), payload.get("notificationId").asText());
        assertEquals(3, payload.get("attempt").asInt());
        assertEquals("notification.delivery", gateway.lastAttributes.get("eventType"));
        assertEquals("1", gateway.lastAttributes.get("schemaVersion"));
        assertFalse(gateway.lastPayload.contains("user"));
    }

    @Test
    void closeDeletesTheReplicaSubscription() {
        FakeGateway gateway = new FakeGateway();
        PubSubDeliveryBus bus = new PubSubDeliveryBus(options(true, "pod-a"), gateway);
        await(bus.start());

        await(bus.close());

        assertEquals(List.of("ws-delivery-pod-a"), gateway.deleted);
        assertTrue(gateway.closed);    }

    private static PubSubDeliveryBus.Options options(boolean required, String instanceId) {
        return new PubSubDeliveryBus.Options("notifications-prod", "notification-delivery",
            "ws-delivery", instanceId, 30, 600, 86400, required);
    }

    private static <T> T await(Future<T> future) {
        return future.toCompletionStage().toCompletableFuture().join();
    }

    private static final class FakeGateway implements PubSubDeliveryBus.Gateway {
        final List<String> created = new ArrayList<>();
        final List<String> deleted = new ArrayList<>();
        boolean failEnsure;
        boolean closed;
        String lastTopic;
        int lastAckDeadline;
        int lastRetention;
        int lastTtl;
        String lastPayload;
        Map<String, String> lastAttributes;

        @Override
        public Future<Void> ensureSubscription(String subscription, String topic,
                                               int ackDeadline, int retention, int ttl) {
            if (failEnsure) {
                return Future.failedFuture("permission denied");
            }
            created.add(subscription);
            lastTopic = topic;
            lastAckDeadline = ackDeadline;
            lastRetention = retention;
            lastTtl = ttl;
            return Future.succeededFuture();
        }

        @Override
        public Future<Void> deleteSubscription(String subscription) {
            deleted.add(subscription);
            return Future.succeededFuture();
        }

        @Override
        public Future<String> publish(String topic, String payload,
                                      Map<String, String> attributes) {
            lastTopic = topic;
            lastPayload = payload;
            lastAttributes = attributes;
            return Future.succeededFuture("message-id");
        }

        @Override
        public Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler) {
            return Future.succeededFuture();
        }

        @Override
        public Future<Void> close() {
            closed = true;
            return Future.succeededFuture();
        }
    }
}
