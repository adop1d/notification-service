package com.notifications.temporal;

import com.notifications.temporal.activities.*;

import io.temporal.activity.ActivityOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.Promise;
import io.temporal.workflow.Async;

import java.time.Duration;
import java.time.Instant;

/**
 * Implementation of NotificationDeliveryWorkflow orchestrating delivery lifecycle.
 * States: scheduled -> (timer fires) -> check connection -> push -> persist delivery,
 * with retry/backoff on failure and external cancel signal support.
 */
public class NotificationDeliveryWorkflowImpl implements NotificationDeliveryWorkflow {

    private final ActivityOptions activityOptions = ActivityOptions.newBuilder()
        .setStartToCloseTimeout(java.time.Duration.ofMinutes(5))
        .build();

    private final WaitUntilScheduledActivity waitActivity =
        Workflow.newActivityStub(WaitUntilScheduledActivity.class, activityOptions);
    private final CheckConnectionActivity checkActivity =
        Workflow.newActivityStub(CheckConnectionActivity.class, activityOptions);
    private final PushWebSocketActivity pushActivity =
        Workflow.newActivityStub(PushWebSocketActivity.class, activityOptions);
    private final PersistDeliveryActivity persistActivity =
        Workflow.newActivityStub(PersistDeliveryActivity.class, activityOptions);
    private final RetryWithBackoffActivity retryActivity =
        Workflow.newActivityStub(RetryWithBackoffActivity.class, activityOptions);

    private volatile boolean cancelled = false;

    @Override
    public void run(NotificationDeliveryInput input) {
        // Wait until the scheduled arrival time (Temporal timer, no real thread block)
        Promise<Void> waitPromise = Async.procedure(() -> waitActivity.waitUntil(input.scheduledAt()));
        // Listen for cancel signal concurrently while waiting
        Workflow.await(() -> cancelled || waitPromise.isCompleted());

        if (cancelled) {
            // Terminal: cancelled, no delivery
            return;
        }

        // Check if the user has an active WebSocket connection
        boolean connected = checkActivity.checkConnection(input.userId());

        if (connected) {
            // Push to connected client
            pushActivity.pushNotification(input.userId(), input.title(), input.body(),
                java.time.Instant.now().toString());
            // Persist delivery outcome as delivered
            persistActivity.persistDelivery(input.notificationId(), "delivered",
                java.time.Instant.now().toString(), null);
        } else {
            // Offline: mark sending and retry with backoff until max attempts
            persistActivity.persistDelivery(input.notificationId(), "sending",
                null, null);
            boolean delivered = retryActivity.retryWithBackoff(
                input.userId(), input.title(), input.body(), 5);
            if (delivered) {
                persistActivity.persistDelivery(input.notificationId(), "delivered",
                    java.time.Instant.now().toString(), null);
            } else {
                persistActivity.persistDelivery(input.notificationId(), "failed",
                    java.time.Instant.now().toString(), "max attempts exhausted");
            }
        }
    }

    @Override
    public void cancel() {
        this.cancelled = true;
    }
}
