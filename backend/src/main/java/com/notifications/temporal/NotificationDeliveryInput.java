package com.notifications.temporal;

import java.time.Instant;

/**
 * Input to the delivery workflow. {@code channel} null/blank means WebSocket;
 * external channels use their own attempt budget.
 */
public record NotificationDeliveryInput(
    String notificationId,
    String userId,
    Instant scheduledAt,
    String title,
    String body,
    String channel,
    int maxAttempts
) {
    public NotificationDeliveryInput(String notificationId, String userId, Instant scheduledAt,
                                     String title, String body, int maxAttempts) {
        this(notificationId, userId, scheduledAt, title, body, null, maxAttempts);
    }
}
