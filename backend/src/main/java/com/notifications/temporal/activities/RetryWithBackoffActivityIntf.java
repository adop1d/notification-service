package com.notifications.temporal.activities;

import io.temporal.activity.ActivityInterface;
import io.temporal.activity.ActivityMethod;

/**
 * Interface for computing exponential backoff for delivery retries.
 */
@ActivityInterface
public interface RetryWithBackoffActivityIntf {

    @ActivityMethod
    boolean retryWithBackoff(String userId, String title, String body, int maxAttempts);
}
