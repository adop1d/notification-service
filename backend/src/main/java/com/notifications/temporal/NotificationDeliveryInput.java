package com.notifications.temporal;

import java.time.Instant;

/** Input to the delivery workflow. */
public record NotificationDeliveryInput(
    String notificationId,
    String userId,
    Instant scheduledAt,
    String title,
    String body,
    int maxAttempts
) {}
