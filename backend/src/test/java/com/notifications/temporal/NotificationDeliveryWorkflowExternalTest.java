package com.notifications.temporal;

import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import com.notifications.temporal.activities.CheckConnectionActivityIntf;
import com.notifications.temporal.activities.PersistDeliveryActivityIntf;
import com.notifications.temporal.activities.PushWebSocketActivityIntf;
import com.notifications.temporal.activities.RetryWithBackoffActivityIntf;
import com.notifications.temporal.activities.SendExternalNotificationActivityIntf;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Exactly-once and fallback matrix for the external delivery branch. */
class NotificationDeliveryWorkflowExternalTest {

    private static final class NoCheck implements CheckConnectionActivityIntf {
        final AtomicInteger calls = new AtomicInteger();
        @Override
        public boolean checkConnection(String userId) {
            calls.incrementAndGet();
            return true;
        }
    }

    private static final class NoPush implements PushWebSocketActivityIntf {
        final AtomicInteger calls = new AtomicInteger();
        @Override
        public boolean pushNotification(String notificationId, String userId, String title,
                                        String body, String scheduledAt, String deliveredAt) {
            calls.incrementAndGet();
            return true;
        }
    }

    private static final class Persist implements PersistDeliveryActivityIntf {
        final AtomicInteger markSending = new AtomicInteger();
        volatile String status;
        volatile String deliveredProviderId;
        volatile String errorCode;
        volatile String errorMessage;

        @Override
        public void markSending(String notificationId) {
            markSending.incrementAndGet();
        }

        @Override
        public void persistDelivery(String notificationId, String status,
                                    String deliveredAt, String errorMessage) {
            this.status = status;
            this.errorMessage = errorMessage;
        }

        @Override
        public void persistExternalDelivered(String notificationId, String providerMessageId) {
            this.status = "delivered";
            this.deliveredProviderId = providerMessageId;
        }

        @Override
        public void persistExternalFailed(String notificationId, String errorCode,
                                          String errorMessage) {
            this.status = "failed";
            this.errorCode = errorCode;
            this.errorMessage = errorMessage;
        }
    }

    private static final class Backoff implements RetryWithBackoffActivityIntf {
        @Override
        public long calculateBackoffMs(int attempt) {
            return 0;
        }
    }

    private static NotificationDeliveryInput input(String channel, int maxAttempts) {
        return new NotificationDeliveryInput(UUID.randomUUID().toString(), "user-1",
            Instant.now().plusSeconds(60), "title", "body", channel, maxAttempts);
    }

    private static NotificationDeliveryWorkflowImpl workflow(Persist persist,
                                                             SendExternalNotificationActivityIntf send,
                                                             NoCheck check, NoPush push) {
        return new NotificationDeliveryWorkflowImpl(check, push, persist, new Backoff(), send) {
            @Override
            boolean awaitReconnectOrCancel(java.time.Duration timeout) {
                return false;
            }
        };
    }

    @Test
    void acceptedEmailWritesDeliveredWithProviderMessageId() {
        Persist persist = new Persist();
        NoCheck check = new NoCheck();
        NoPush push = new NoPush();
        NotificationDeliveryWorkflowImpl workflow = workflow(persist,
            request -> ExternalDeliveryResult.accepted("resend-id"), check, push);

        workflow.deliverExternal(input("email", 3));

        assertEquals("delivered", persist.status);
        assertEquals("resend-id", persist.deliveredProviderId);
        assertEquals(1, persist.markSending.get());
        assertEquals(0, check.calls.get(), "external delivery never checks WS presence");
        assertEquals(0, push.calls.get(), "external delivery never uses the WS bus");
    }

    @Test
    void transientFailuresRetryUntilExhaustedThenProviderUnavailable() {
        Persist persist = new Persist();
        AtomicInteger calls = new AtomicInteger();
        NotificationDeliveryWorkflowImpl workflow = workflow(persist, request -> {
            calls.incrementAndGet();
            return ExternalDeliveryResult.transientFailure("provider_unavailable", "down");
        }, new NoCheck(), new NoPush());

        workflow.deliverExternal(input("webpush", 3));

        assertEquals(3, calls.get());
        assertEquals(3, persist.markSending.get());
        assertEquals("failed", persist.status);
        assertEquals("provider_unavailable", persist.errorCode);
    }

    @Test
    void permanentFailureStopsWithoutFallback() {
        Persist persist = new Persist();
        NoCheck check = new NoCheck();
        NoPush push = new NoPush();
        NotificationDeliveryWorkflowImpl workflow = workflow(persist,
            request -> ExternalDeliveryResult.permanentFailure("destination_invalid", "gone"),
            check, push);

        workflow.deliverExternal(input("email", 5));

        assertEquals("failed", persist.status);
        assertEquals("destination_invalid", persist.errorCode);
        assertEquals(1, persist.markSending.get(), "permanent failures are not retried");
        assertEquals(0, check.calls.get());
        assertEquals(0, push.calls.get());
    }

    @Test
    void missingExternalActivityFailsClosedAsProviderNotActive() {
        Persist persist = new Persist();
        NotificationDeliveryWorkflowImpl workflow = workflow(persist, null,
            new NoCheck(), new NoPush());

        workflow.deliverExternal(input("email", 2));

        assertEquals("failed", persist.status);
        assertEquals("provider_not_active", persist.errorCode);
    }

    @Test
    void cancelBeforeAttemptWritesCancelled() {
        Persist persist = new Persist();
        AtomicInteger calls = new AtomicInteger();
        NotificationDeliveryWorkflowImpl workflow = workflow(persist, request -> {
            calls.incrementAndGet();
            return ExternalDeliveryResult.accepted("id");
        }, new NoCheck(), new NoPush());

        workflow.cancel();
        workflow.deliverExternal(input("email", 2));

        assertEquals("cancelled", persist.status);
        assertEquals(0, calls.get());
    }

    @Test
    void emailFailureNeverCallsFcmOrWebSocket() {
        Persist persist = new Persist();
        NoPush push = new NoPush();
        NotificationDeliveryWorkflowImpl workflow = workflow(persist,
            request -> {
                assertEquals("email", request.channel());
                return ExternalDeliveryResult.permanentFailure("provider_rejected", "bad");
            }, new NoCheck(), push);

        workflow.deliverExternal(input("email", 2));

        assertEquals("failed", persist.status);
        assertEquals(0, push.calls.get());
    }
}
