package com.notifications.delivery;

import java.util.function.Function;

import io.vertx.core.Future;

/**
 * Transport for delivery events. A completed handler future acknowledges the
 * event; a failed one requests redelivery (or is dropped by the local bus).
 */
public interface DeliveryBus {

    /** Publish one event. At-least-once; failures are transient for the caller. */
    Future<Void> publish(DeliveryEvent event);

    /**
     * Subscribe this replica. The handler completes when the event is handled
     * and may be acknowledged; a failed future means it should be redelivered.
     */
    Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler);

    /** Stop consuming and release transport resources. */
    Future<Void> close();
}
