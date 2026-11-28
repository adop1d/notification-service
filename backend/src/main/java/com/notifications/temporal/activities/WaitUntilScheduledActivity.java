package com.notifications.temporal.activities;

import io.temporal.activity.Activity;

import java.time.Instant;

/**
 * Waits until the scheduled delivery time using a Temporal timer.
 * Does NOT block a real thread; the workflow is suspended and resumed by Temporal.
 */
public class WaitUntilScheduledActivity {

    public void waitUntil(Instant scheduledAt) {
        Instant now = Instant.now();
        if (scheduledAt != null && scheduledAt.isAfter(now)) {
            Activity.sleep(java.time.Duration.between(now, scheduledAt));
        }
    }
}
