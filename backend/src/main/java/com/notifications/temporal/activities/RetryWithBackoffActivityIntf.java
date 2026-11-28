package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for computing exponential backoff for delivery retries.
 * Note: retry logic lives in NotificationDeliveryWorkflowImpl.deliver() using Workflow.sleep();
 * this interface exposes retryWithBackoff for test compatibility and calculateBackoffMs.
 */
@ActivityInterface
public interface RetryWithBackoffActivityIntf {

    @ActivityMethod
    boolean retryWithBackoff(String userId, String title, String body, int maxAttempts);
}
