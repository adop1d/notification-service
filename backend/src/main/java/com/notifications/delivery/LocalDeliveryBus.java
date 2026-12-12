package com.notifications.delivery;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import io.vertx.core.Future;

/**
 * In-process transport for local development only. It is selected explicitly
 * by APP_ENV=local plus DELIVERY_TRANSPORT=inmemory; the configuration loader
 * rejects it in cloud environments.
 */
public class LocalDeliveryBus implements DeliveryBus {

    private final List<Function<DeliveryEvent, Future<Void>>> handlers =
        new CopyOnWriteArrayList<>();

    @Override
    public Future<Void> publish(DeliveryEvent event) {
        Future<Void> result = Future.succeededFuture();
        for (Function<DeliveryEvent, Future<Void>> handler : handlers) {
            result = result.compose(ignored -> handler.apply(event));
        }
        return result;
    }

    @Override
    public Future<Void> subscribe(Function<DeliveryEvent, Future<Void>> handler) {
        handlers.add(handler);
        return Future.succeededFuture();
    }

    @Override
    public Future<Void> close() {
        handlers.clear();
        return Future.succeededFuture();
    }
}
