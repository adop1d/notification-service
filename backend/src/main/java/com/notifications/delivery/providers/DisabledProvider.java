package com.notifications.delivery.providers;

import com.notifications.delivery.ExternalDeliveryProvider;
import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import io.vertx.core.Future;

/** Returned when EXTERNAL_DELIVERY_PROVIDER=none: refuses instead of falling back. */
public class DisabledProvider implements ExternalDeliveryProvider {

    @Override
    public String name() {
        return "none";
    }

    @Override
    public Future<ExternalDeliveryResult> send(ExternalDeliveryRequest request) {
        return Future.succeededFuture(ExternalDeliveryResult.permanentFailure(
            "provider_not_active", "external delivery provider is not active"));
    }
}
