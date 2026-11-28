package com.notifications.temporal;

import com.notifications.temporal.activities.CheckConnectionActivity;
import com.notifications.temporal.activities.PersistDeliveryActivity;
import com.notifications.temporal.activities.PushWebSocketActivity;
import com.notifications.temporal.activities.RetryWithBackoffActivity;
import com.notifications.temporal.activities.WaitUntilScheduledActivity;
import io.vertx.core.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T021: Unit test for cancel signal handling in NotificationDeliveryWorkflowImpl.
 * Verifies cancel signal cancels workflow; cancelled notification never delivered or retried.
 */
class NotificationDeliveryWorkflowImplTest {

    private static class TestWaitUntilScheduledActivity extends WaitUntilScheduledActivity {
        boolean waitCalled = false;
        @Override
        public Future<Void> waitUntil(java.time.Instant scheduledAt) {
            waitCalled = true;
            return Future.succeededFuture();
        }
    }

    private static class TestCheckConnectionActivity extends CheckConnectionActivity {
        boolean connected = false;
        public TestCheckConnectionActivity(boolean connected) { super(null); this.connected = connected; }
        @Override
        public boolean checkConnection(String userId) { return connected; }
    }

    private static class TestPushWebSocketActivity extends PushWebSocketActivity {
        boolean pushCalled = false;
        public TestPushWebSocketActivity() { super((userId, message) -> {}); }
        @Override
        public void pushNotification(String userId, String title, String body, String deliveredAt) {
            pushCalled = true;
        }
    }

    private static class TestPersistDeliveryActivity extends PersistDeliveryActivity {
        String lastStatus = null;
        String lastError = null;
        public TestPersistDeliveryActivity() { super(null); }
        @Override
        public Future<Void> persistDelivery(String notificationId, String status,
                                            String deliveredAt, String errorMessage) {
            this.lastStatus = status;
            this.lastError = errorMessage;
            return Future.succeededFuture();
        }
    }

    private static class TestRetryWithBackoffActivity extends RetryWithBackoffActivity {
        boolean retryCalled = false;
        public TestRetryWithBackoffActivity() { super(1L); }
        @Override
        public boolean retryWithBackoff(String userId, String title, String body, int maxAttempts) {
            retryCalled = true;
            return false;
        }
    }

    @Test
    @DisplayName("Cancel signal prevents delivery - status becomes cancelled")
    void cancelPreventsDelivery() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();
        TestRetryWithBackoffActivity retryActivity = new TestRetryWithBackoffActivity();

        NotificationDeliveryWorkflowImpl workflow = new NotificationDeliveryWorkflowImpl(
            new TestWaitUntilScheduledActivity(),
            new TestCheckConnectionActivity(true),
            pushActivity,
            persistActivity,
            retryActivity);

        UUID notificationId = UUID.randomUUID();
        Instant future = Instant.now().plusSeconds(60);
        NotificationDeliveryInput input = new NotificationDeliveryInput(
            notificationId.toString(), "user-1", future, "title", "body", 5);

        // Simulate cancel signal arriving before delivery
        workflow.cancel();
        // Invoke deliver directly (cancelled path)
        workflow.deliver(input);

        // Cancel should mark status cancelled, not delivered
        assertEquals("cancelled", persistActivity.lastStatus,
            "Cancelled notification should have status cancelled");
        assertFalse(pushActivity.pushCalled, "Push should not be called after cancel");
        assertFalse(retryActivity.retryCalled, "Retry should not be called after cancel");
    }

    @Test
    @DisplayName("Cancelled workflow does not push even if connected")
    void cancelledNoPushEvenIfConnected() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();

        NotificationDeliveryWorkflowImpl workflow = new NotificationDeliveryWorkflowImpl(
            new TestWaitUntilScheduledActivity(),
            new TestCheckConnectionActivity(true),
            pushActivity,
            persistActivity,
            new TestRetryWithBackoffActivity());

        UUID notificationId = UUID.randomUUID();
        Instant future = Instant.now().plusSeconds(60);
        NotificationDeliveryInput input = new NotificationDeliveryInput(
            notificationId.toString(), "user-1", future, "title", "body", 5);

        workflow.cancel();
        workflow.deliver(input);

        assertEquals("cancelled", persistActivity.lastStatus,
            "Cancelled notification should have status cancelled");
        assertFalse(pushActivity.pushCalled, "Push should not be called after cancel");
    }

    @Test
    @DisplayName("Retry exhaustion marks notification as failed after max attempts when always offline")
    void retryExhaustionMarksFailed() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();

        NotificationDeliveryWorkflowImpl workflow = new NotificationDeliveryWorkflowImpl(
            new TestWaitUntilScheduledActivity(),
            new TestCheckConnectionActivity(false), // always offline
            new TestPushWebSocketActivity(),
            persistActivity,
            new TestRetryWithBackoffActivity());

        UUID notificationId = UUID.randomUUID();
        Instant future = Instant.now().plusSeconds(60);
        NotificationDeliveryInput input = new NotificationDeliveryInput(
            notificationId.toString(), "user-1", future, "title", "body", 2);

        workflow.deliver(input);

        // After max attempts, status should be failed
        assertEquals("failed", persistActivity.lastStatus,
            "Notification should be marked failed after max attempts");
        assertTrue(persistActivity.lastError.contains("max attempts exhausted"),
            "Error message should indicate exhaustion");
    }

    @Test
    @DisplayName("Connected user gets notification delivered immediately")
    void connectedUserGetsDelivered() {
        TestPersistDeliveryActivity persistActivity = new TestPersistDeliveryActivity();
        TestPushWebSocketActivity pushActivity = new TestPushWebSocketActivity();

        NotificationDeliveryWorkflowImpl workflow = new NotificationDeliveryWorkflowImpl(
            new TestWaitUntilScheduledActivity(),
            new TestCheckConnectionActivity(true), // connected
            pushActivity,
            persistActivity,
            new TestRetryWithBackoffActivity());

        UUID notificationId = UUID.randomUUID();
        Instant future = Instant.now().plusSeconds(60);
        NotificationDeliveryInput input = new NotificationDeliveryInput(
            notificationId.toString(), "user-1", future, "title", "body", 3);

        workflow.deliver(input);

        // Connected user: delivered immediately on first attempt
        assertEquals("delivered", persistActivity.lastStatus,
            "Connected user should get delivered immediately");
        assertTrue(pushActivity.pushCalled, "Push should be called when connected");
    }
}
