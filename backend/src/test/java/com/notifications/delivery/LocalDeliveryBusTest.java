package com.notifications.delivery;

import io.vertx.core.Future;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalDeliveryBusTest {

    @Test
    void duplicateEventsAreDeliveredTwiceWithoutDeduplication() {
        LocalDeliveryBus bus = new LocalDeliveryBus();
        AtomicInteger handled = new AtomicInteger();
        await(bus.subscribe(event -> {
            handled.incrementAndGet();
            return Future.succeededFuture();
        }));
        DeliveryEvent event = new DeliveryEvent(UUID.randomUUID(), 1);

        await(bus.publish(event));
        await(bus.publish(event));

        // Deduplication belongs to the consumer's status check, not the bus.
        assertEquals(2, handled.get());
        await(bus.close());
    }

    @Test
    void noLocalSocketHandlerAcknowledgesWithoutRetry() {
        LocalDeliveryBus bus = new LocalDeliveryBus();
        AtomicInteger looks = new AtomicInteger();
        await(bus.subscribe(event -> {
            // A consumer without the local socket acknowledges and writes nothing.
            looks.incrementAndGet();
            return Future.succeededFuture();
        }));

        await(bus.publish(new DeliveryEvent(UUID.randomUUID(), 2)));

        assertEquals(1, looks.get());
        await(bus.close());
    }

    @Test
    void handlerFailureIsReportedToThePublisher() {
        LocalDeliveryBus bus = new LocalDeliveryBus();
        await(bus.subscribe(event -> Future.failedFuture("database unavailable")));

        assertTrue(bus.publish(new DeliveryEvent(UUID.randomUUID(), 1)).failed());
        await(bus.close());
    }

    @Test
    void closeStopsDeliveries() {
        LocalDeliveryBus bus = new LocalDeliveryBus();
        AtomicInteger handled = new AtomicInteger();
        await(bus.subscribe(event -> {
            handled.incrementAndGet();
            return Future.succeededFuture();
        }));

        await(bus.close());
        await(bus.publish(new DeliveryEvent(UUID.randomUUID(), 1)));

        assertEquals(0, handled.get());
    }

    private static <T> T await(Future<T> future) {
        return future.toCompletionStage().toCompletableFuture().join();
    }
}
