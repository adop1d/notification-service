package com.notifications.delivery;

import java.util.UUID;

/**
 * Minimal cross-replica delivery envelope. It deliberately carries no user id
 * and no notification content: the consumer loads the row to learn the owner.
 */
public record DeliveryEvent(UUID notificationId, int attempt) {

    public DeliveryEvent {
        if (notificationId == null) {
            throw new IllegalArgumentException("notificationId is required");
        }
        if (attempt < 1) {
            throw new IllegalArgumentException("attempt must be >= 1");
        }
    }
}
