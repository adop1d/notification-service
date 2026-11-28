package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for checking if a user has an active WebSocket connection.
 */
@ActivityInterface
public interface CheckConnectionActivityIntf {

    @ActivityMethod
    boolean checkConnection(String userId);
}
