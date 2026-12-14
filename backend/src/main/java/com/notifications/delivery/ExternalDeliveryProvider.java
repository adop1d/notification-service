package com.notifications.delivery;

import io.vertx.core.Future;

/** A single external channel provider (Resend or FCM). */
public interface ExternalDeliveryProvider {

    String name();

    Future<ExternalDeliveryResult> send(ExternalDeliveryRequest request);
}
