package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for pushing a notification to a WebSocket session.
 * Returns true only when the bytes were written and the row was marked delivered.
 */
@ActivityInterface
public interface PushWebSocketActivityIntf {

    @ActivityMethod
    boolean pushNotification(String notificationId, String userId, String title,
                             String body, String scheduledAt, String deliveredAt);
}
