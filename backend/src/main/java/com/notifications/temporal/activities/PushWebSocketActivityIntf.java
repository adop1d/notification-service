package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for pushing a notification to a WebSocket session.
 */
@ActivityInterface
public interface PushWebSocketActivityIntf {

    @ActivityMethod
    void pushNotification(String userId, String title, String body, String deliveredAt);
}
