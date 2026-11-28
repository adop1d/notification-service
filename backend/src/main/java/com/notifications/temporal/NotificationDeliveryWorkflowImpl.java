package com.notifications.temporal;

import com.notifications.temporal.activities.*;

import io.temporal.activity.ActivityOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.Promise;
import io.vertx.core.Future;

import java.time.Duration;
import java.time.Instant;

/**
 * Implementation of NotificationDeliveryWorkflow orchestrating delivery lifecycle.
 * States: scheduled -> (timer fires) -> check connection -> push -> persist delivery,
 * with retry/backoff on failure and external cancel signal support.
 * Cancel takes precedence over any in-flight delivery attempt.
 *
 * Activities are injected via the constructor so the workflow can be unit-tested
 * without a Temporal server. The default constructor creates real Temporal activity
 * stubs for production use.
 */
public class NotificationDeliveryWorkflowImpl implements NotificationDeliveryWorkflow {

    private final WaitUntilScheduledActivity waitActivity;
    private final CheckConnectionActivity checkActivity;
    private final PushWebSocketActivity pushActivity;
    private final PersistDeliveryActivity persistActivity;
    private final RetryWithBackoffActivity retryActivity;

    private final ActivityOptions activityOptions = ActivityOptions.newBuilder()
        .setStartToCloseTimeout(Duration.ofMinutes(5))
        .build();

    private volatile boolean cancelled = false;

    /** Production constructor: creates real Temporal activity stubs. */
    public NotificationDeliveryWorkflowImpl() {
        this.waitActivity = Workflow.newActivityStub(WaitUntilScheduledActivity.class, activityOptions);
        this.checkActivity = Workflow.newActivityStub(CheckConnectionActivity.class, activityOptions);
        this.pushActivity = Workflow.newActivityStub(PushWebSocketActivity.class, activityOptions);
        this.persistActivity = Workflow.newActivityStub(PersistDeliveryActivity.class, activityOptions);
        this.retryActivity = Workflow.newActivityStub(RetryWithBackoffActivity.class, activityOptions);
    }

    /** Test constructor: injects activity stubs. */
    NotificationDeliveryWorkflowImpl(WaitUntilScheduledActivity waitActivity,
                                     CheckConnectionActivity checkActivity,
                                     PushWebSocketActivity pushActivity,
                                     PersistDeliveryActivity persistActivity,
                                     RetryWithBackoffActivity retryActivity) {
        this.waitActivity = waitActivity;
        this.checkActivity = checkActivity;
        this.pushActivity = pushActivity;
        this.persistActivity = persistActivity;
        this.retryActivity = retryActivity;
    }

    @Override
    public void run(NotificationDeliveryInput input) {
        // T040: Real Temporal timer waiting until scheduledAt (suspends workflow coroutine, no real thread block).
        Duration delay = Duration.between(Instant.now(), input.scheduledAt());
        if (delay.isNegative() || delay.isZero()) {
            delay = Duration.ZERO;
        }
        Promise<Void> timer = Workflow.newTimer(delay);

        // Await either the scheduled timer firing or an external cancel signal.
        // Cancel takes precedence over delivery.
        Workflow.await(() -> cancelled || timer.isCompleted());

        if (cancelled) {
            // Terminal: cancelled, no delivery
            persistActivity.persistDelivery(input.notificationId(), "cancelled",
                Instant.now().toString(), "cancelled before delivery");
            return;
        }

        deliver(input);
    }

    /**
     * Core delivery logic: check connection, push if connected, retry with backoff if offline,
     * then persist the outcome. Extracted for unit testing without Temporal context.
     */
    void deliver(NotificationDeliveryInput input) {
        if (cancelled) {
            // Terminal: cancelled, no delivery
            persistActivity.persistDelivery(input.notificationId(), "cancelled",
                Instant.now().toString(), "cancelled before delivery");
            return;
        }

        // Check if the user has an active WebSocket connection
        boolean connected = checkActivity.checkConnection(input.userId());

        if (connected) {
            // Push to connected client
            pushActivity.pushNotification(input.userId(), input.title(), input.body(),
                Instant.now().toString());
            // Persist delivery outcome as delivered
            persistActivity.persistDelivery(input.notificationId(), "delivered",
                Instant.now().toString(), null);
        } else {
            // Offline: retry with backoff up to maxAttempts
            int maxAttempts = input.maxAttempts();
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                if (cancelled) {
                    persistActivity.persistDelivery(input.notificationId(), "cancelled",
                        Instant.now().toString(), "cancelled during retry");
                    return;
                }
                // Mark sending and increment attempts
                persistActivity.persistDelivery(input.notificationId(), "sending",
                    null, "attempt " + attempt + " of " + maxAttempts);
                // Real backoff delay between attempts using Workflow.sleep (durable, survives restarts)
                long backoffMs = retryActivity.calculateBackoffMs(attempt);
                Workflow.sleep(Duration.ofMillis(backoffMs));
                // Check connection again after backoff
                connected = checkActivity.checkConnection(input.userId());
                if (connected) {
                    pushActivity.pushNotification(input.userId(), input.title(), input.body(),
                        Instant.now().toString());
                    persistActivity.persistDelivery(input.notificationId(), "delivered",
                        Instant.now().toString(), null);
                    return;
                }
            }
            // Exhausted all attempts without connection
            persistActivity.persistDelivery(input.notificationId(), "failed",
                Instant.now().toString(), "max attempts exhausted");
        }
    }

    @Override
    public void cancel() {
        this.cancelled = true;
    }
}
