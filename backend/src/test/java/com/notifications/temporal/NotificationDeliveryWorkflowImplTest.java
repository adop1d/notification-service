package com.notifications.temporal;

import com.notifications.temporal.activities.CheckConnectionActivityIntf;
import com.notifications.temporal.activities.PersistDeliveryActivityIntf;
import com.notifications.temporal.activities.PushWebSocketActivityIntf;
import com.notifications.temporal.activities.RetryWithBackoffActivityIntf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for cancel/reconnect handling in NotificationDeliveryWorkflowImpl.
 */
class NotificationDeliveryWorkflowImplTest {

    private static class TestCheckConnectionActivity implements CheckConnectionActivityIntf {
        boolean connected = false;
        public TestCheckConnectionActivity(boolean connected) { this.connected = connected; }
        @Override
        public boolean checkConnection(String userId) { return connected; }
    }

    private static class TestPushWebSocketActivity implements PushWebSocketActivityIntf {
        boolean pushCalled = false;
        boolean result = true;
        @Override
        public boolean pushNotification(String notificationId, String userId, String title,
                                        String body, String scheduledAt, String deliveredAt) {
            pushCalled = true;
            return result;
        }
    }

    private static class TestPersistDeliveryActivity implements PersistDeliveryActivityIntf {
        String lastStatus = null;
        String lastError = null;
        int markSendingCount = 0;
        @Override
        public void markSending(String notificationId) {
            markSendingCount++;
        }
        @Override
        public void persistDelivery(String notificationId, String status,
                                   String deliveredAt, String errorMessage) {
            this.lastStatus = status;
            this.lastError = errorMessage;
        }
    }

    private static class TestRetryWithBackoffActivity implements RetryWithBackoffActivityIntf {
        @Override
        public long calculateBackoffMs(int attempt) {
            return 0;
        }
    }

    private static NotificationDeliveryWorkflowImpl workflow(
        boolean connected, TestPushWebSocketActivity push,
        TestPersistDeliveryActivity persist) {
        return new NotificationDeliveryWorkflowImpl(
            new TestCheckConnectionActivity(connected),
            push,
            persist,
            new TestRetryWithBackoffActivity()) {
            @Override
            boolean awaitReconnectOrCancel(java.time.Duration timeout) {
                return false;
            }
        };
    }

    private static NotificationDeliveryInput input(int maxAttempts) {
        return new NotificationDeliveryInput(
            UUID.randomUUID().toString(), "user-1", Instant.now().plusSeconds(60),
            "title", "body", maxAttempts);
    }

    @Test
    @DisplayName("Cancel signal prevents delivery - status becomes cancelled")
    void cancelPreventsDelivery() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();
        NotificationDeliveryWorkflowImpl workflow = workflow(true, pushActivity, persistActivity);

        workflow.cancel();
        workflow.deliver(input(5));

        assertEquals("cancelled", persistActivity.lastStatus);
        assertFalse(pushActivity.pushCalled, "Push should not be called after cancel");
        assertEquals(0, persistActivity.markSendingCount);
    }

    @Test
    @DisplayName("Cancelled workflow does not push even if connected")
    void cancelledNoPushEvenIfConnected() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();
        NotificationDeliveryWorkflowImpl workflow = workflow(true, pushActivity, persistActivity);

        workflow.cancel();
        workflow.deliver(input(5));

        assertEquals("cancelled", persistActivity.lastStatus);
        assertFalse(pushActivity.pushCalled);
    }

    @Test
    @DisplayName("Retry exhaustion marks notification as undelivered when never connected")
    void retryExhaustionMarksUndelivered() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        NotificationDeliveryWorkflowImpl workflow = workflow(false,
            new TestPushWebSocketActivity(), persistActivity);

        workflow.deliver(input(2));

        assertEquals("undelivered", persistActivity.lastStatus);
        assertTrue(persistActivity.lastError.contains("no live connection"));
        assertEquals(2, persistActivity.markSendingCount);
    }

    @Test
    @DisplayName("Push failure while connected marks the notification as failed")
    void pushFailureMarksFailed() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();
        pushActivity.result = false;
        NotificationDeliveryWorkflowImpl workflow = workflow(true, pushActivity, persistActivity);

        workflow.deliver(input(2));

        assertEquals("failed", persistActivity.lastStatus);
        assertTrue(persistActivity.lastError.contains("push failed"));
        assertEquals(2, persistActivity.markSendingCount);
    }

    @Test
    @DisplayName("Connected user gets notification delivered immediately")
    void connectedUserGetsDelivered() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();
        NotificationDeliveryWorkflowImpl workflow = workflow(true, pushActivity, persistActivity);

        workflow.deliver(input(3));

        assertTrue(pushActivity.pushCalled, "Push should be called when connected");
        assertEquals(1, persistActivity.markSendingCount);
        assertNotEquals("failed", persistActivity.lastStatus);
    }

    @Test
    @DisplayName("Reconnect during backoff triggers an immediate retry")
    void reconnectTriggersImmediateRetry() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();
        NotificationDeliveryWorkflowImpl workflow = new NotificationDeliveryWorkflowImpl(
            new TestCheckConnectionActivity(false),
            pushActivity,
            persistActivity,
            new TestRetryWithBackoffActivity()) {
            @Override
            boolean awaitReconnectOrCancel(java.time.Duration timeout) {
                reconnect();
                return true;
            }
        };

        workflow.deliver(input(1));

        assertEquals(1, persistActivity.markSendingCount);
        assertEquals("undelivered", persistActivity.lastStatus);
    }
}
