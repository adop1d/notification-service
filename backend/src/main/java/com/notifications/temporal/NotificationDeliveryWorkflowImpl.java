package com.notifications.temporal;

import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import com.notifications.temporal.activities.*;

import io.temporal.activity.ActivityOptions;
import io.temporal.workflow.Workflow;
import io.temporal.workflow.Promise;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Implementation of NotificationDeliveryWorkflow orchestrating delivery lifecycle.
 * States: scheduled -> (timer fires) -> check connection -> push -> persist delivery,
 * with retry/backoff on failure and external cancel/reconnect signal support.
 * Cancel takes precedence over any in-flight delivery attempt.
 *
 * External channels (email, webpush) take a separate branch that never touches
 * connection presence or the WebSocket delivery bus.
 *
 * Activities are injected via the constructor so the workflow can be unit-tested
 * without a Temporal server. The default constructor creates real Temporal activity
 * stubs for production use.
 */
public class NotificationDeliveryWorkflowImpl implements NotificationDeliveryWorkflow {

    private final CheckConnectionActivityIntf checkActivity;
    private final PushWebSocketActivityIntf pushActivity;
    private final PersistDeliveryActivityIntf persistActivity;
    private final RetryWithBackoffActivityIntf retryActivity;
    private final SendExternalNotificationActivityIntf externalActivity;

    private final ActivityOptions activityOptions = ActivityOptions.newBuilder()
        .setStartToCloseTimeout(Duration.ofMinutes(5))
        .build();

    private volatile boolean cancelled = false;
    private volatile boolean reconnected = false;

    /** Production constructor: creates real Temporal activity stubs. */
    public NotificationDeliveryWorkflowImpl() {
        this.checkActivity = Workflow.newActivityStub(CheckConnectionActivityIntf.class, activityOptions);
        this.pushActivity = Workflow.newActivityStub(PushWebSocketActivityIntf.class, activityOptions);
        this.persistActivity = Workflow.newActivityStub(PersistDeliveryActivityIntf.class, activityOptions);
        this.retryActivity = Workflow.newActivityStub(RetryWithBackoffActivityIntf.class, activityOptions);
        this.externalActivity = Workflow.newActivityStub(
            SendExternalNotificationActivityIntf.class, activityOptions);
    }

    /** Test constructor: injects activity stubs. */
    NotificationDeliveryWorkflowImpl(CheckConnectionActivityIntf checkActivity,
                                     PushWebSocketActivityIntf pushActivity,
                                     PersistDeliveryActivityIntf persistActivity,
                                     RetryWithBackoffActivityIntf retryActivity) {
        this(checkActivity, pushActivity, persistActivity, retryActivity, null);
    }

    NotificationDeliveryWorkflowImpl(CheckConnectionActivityIntf checkActivity,
                                     PushWebSocketActivityIntf pushActivity,
                                     PersistDeliveryActivityIntf persistActivity,
                                     RetryWithBackoffActivityIntf retryActivity,
                                     SendExternalNotificationActivityIntf externalActivity) {
        this.checkActivity = checkActivity;
        this.pushActivity = pushActivity;
        this.persistActivity = persistActivity;
        this.retryActivity = retryActivity;
        this.externalActivity = externalActivity;
    }

    @Override
    public void run(NotificationDeliveryInput input) {
        // Real Temporal timer waiting until scheduledAt (suspends workflow coroutine, no real thread block).
        // Workflow.currentTimeMillis() is deterministic across replay; max(1) ensures
        // a timer command is always scheduled even when the time has already passed.
        long remainingMs = input.scheduledAt().toEpochMilli() - Workflow.currentTimeMillis();
        Promise<Void> timer = Workflow.newTimer(Duration.ofMillis(Math.max(1, remainingMs)));

        // Await either the scheduled timer firing or an external cancel signal.
        // Cancel takes precedence over delivery.
        Workflow.await(() -> cancelled || timer.isCompleted());

        if (cancelled) {
            persistActivity.persistDelivery(input.notificationId(), "cancelled",
                Instant.now().toString(), "cancelled before delivery");
            return;
        }

        // Version gate: workflows started before 006 keep the old WebSocket path.
        Workflow.getVersion("external-delivery-v1", Workflow.DEFAULT_VERSION, 1);
        if (isExternal(input)) {
            deliverExternal(input);
        } else {
            deliver(input);
        }
    }

    private static boolean isExternal(NotificationDeliveryInput input) {
        return input.channel() != null && !input.channel().isBlank()
            && !"websocket".equals(input.channel());
    }

    /**
     * External delivery: resolve destination, send once per attempt, and write
     * the terminal state under the repository row lock. No presence checks and no
     * WebSocket bus usage.
     */
    void deliverExternal(NotificationDeliveryInput input) {
        if (cancelled) {
            persistActivity.persistDelivery(input.notificationId(), "cancelled",
                Instant.now().toString(), "cancelled before delivery");
            return;
        }
        int maxAttempts = Math.max(1, input.maxAttempts());
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (cancelled) {
                persistActivity.persistDelivery(input.notificationId(), "cancelled",
                    Instant.now().toString(), "cancelled during retry");
                return;
            }
            persistActivity.markSending(input.notificationId());

            ExternalDeliveryResult result = externalActivity == null
                ? ExternalDeliveryResult.permanentFailure("provider_not_active",
                    "external delivery is not configured")
                : externalActivity.send(new ExternalDeliveryRequest(
                    UUID.fromString(input.notificationId()), input.userId(), input.channel(),
                    null, input.title(), input.body()));

            if (result.accepted()) {
                persistActivity.persistExternalDelivered(
                    input.notificationId(), result.providerMessageId());
                return;
            }
            if (result.permanent()) {
                persistActivity.persistExternalFailed(input.notificationId(),
                    result.errorCode(), result.message());
                return;
            }

            long backoffMs = retryActivity.calculateBackoffMs(attempt);
            awaitReconnectOrCancel(Duration.ofMillis(backoffMs));
            if (cancelled) {
                persistActivity.persistDelivery(input.notificationId(), "cancelled",
                    Instant.now().toString(), "cancelled during retry");
                return;
            }
            reconnected = false;
        }
        persistActivity.persistExternalFailed(input.notificationId(), "provider_unavailable",
            "provider unavailable after " + maxAttempts + " attempts");
    }

    /**
     * Core delivery logic: mark sending, check connection, push if connected,
     * retry with backoff if offline, then persist the outcome. Extracted for
     * unit testing without Temporal context.
     */
    void deliver(NotificationDeliveryInput input) {
        if (cancelled) {
            persistActivity.persistDelivery(input.notificationId(), "cancelled",
                Instant.now().toString(), "cancelled before delivery");
            return;
        }

        int maxAttempts = Math.max(1, input.maxAttempts());
        boolean everConnected = false;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (cancelled) {
                persistActivity.persistDelivery(input.notificationId(), "cancelled",
                    Instant.now().toString(), "cancelled during retry");
                return;
            }

            // Increment attempts and move to 'sending' before the push attempt.
            persistActivity.markSending(input.notificationId());

            boolean connected = checkActivity.checkConnection(input.userId());
            everConnected = everConnected || connected;
            if (connected) {
                boolean pushed = pushActivity.pushNotification(
                    input.notificationId(), input.userId(), input.title(), input.body(),
                    input.scheduledAt().toString(), Instant.now().toString());
                if (pushed) {
                    // PushWebSocketActivity persisted 'delivered' under the
                    // per-notification lock, so cancel can no longer win.
                    return;
                }
            }

            long backoffMs = retryActivity.calculateBackoffMs(attempt);
            awaitReconnectOrCancel(Duration.ofMillis(backoffMs));
            if (cancelled) {
                persistActivity.persistDelivery(input.notificationId(), "cancelled",
                    Instant.now().toString(), "cancelled during retry");
                return;
            }
            if (reconnected) {
                // Reconnect short-circuits the remaining backoff.
                reconnected = false;
            }
        }

        // Exhausted all attempts without a successful push. Separate "nobody was
        // connected" from a real push failure so the UI can explain the outcome.
        if (everConnected) {
            persistActivity.persistDelivery(input.notificationId(), "failed",
                Instant.now().toString(), "push failed after " + maxAttempts + " attempts");
        } else {
            persistActivity.persistDelivery(input.notificationId(), "undelivered",
                Instant.now().toString(), "no live connection for " + maxAttempts + " attempts");
        }
    }

    @Override
    public void cancel() {
        this.cancelled = true;
    }

    @Override
    public void reconnect() {
        this.reconnected = true;
    }

    /** Test seam: Workflow.await only works on a workflow thread. */
    boolean awaitReconnectOrCancel(Duration timeout) {
        return Workflow.await(timeout, () -> cancelled || reconnected);
    }
}
