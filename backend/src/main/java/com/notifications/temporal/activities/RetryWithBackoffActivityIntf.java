package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;

/**
 * Interface for computing exponential backoff for delivery retries.
 * Note: retry logic lives in NotificationDeliveryWorkflowImpl.deliver() using Workflow.sleep();
 * this interface exposes calculateBackoffMs for workflow use.
 */
@ActivityInterface
public interface RetryWithBackoffActivityIntf {
}
