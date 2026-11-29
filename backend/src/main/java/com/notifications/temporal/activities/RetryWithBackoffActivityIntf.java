package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for computing exponential backoff for delivery retries.
 * The retry loop lives in NotificationDeliveryWorkflowImpl.deliver().
 */
@ActivityInterface
public interface RetryWithBackoffActivityIntf {

    @ActivityMethod
    long calculateBackoffMs(int attempt);
}
