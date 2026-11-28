package com.notifications.temporal.activities;

import io.vertx.core.Future;
import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

import java.time.Instant;

/**
 * Interface for waiting until a scheduled delivery time.
 */
@ActivityInterface
public interface WaitUntilScheduledActivityIntf {

    @ActivityMethod
    Future<Void> waitUntil(Instant scheduledAt);
}
