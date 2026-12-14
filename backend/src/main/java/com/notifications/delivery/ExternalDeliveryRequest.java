package com.notifications.delivery;

import java.util.UUID;

/**
 * Payload handed to a provider. The destination (email address or device token)
 * is resolved at send time and never echoed back in logs or API responses.
 */
public record ExternalDeliveryRequest(
    UUID notificationId,
    String userId,
    String channel,
    String destination,
    String title,
    String body
) {}
