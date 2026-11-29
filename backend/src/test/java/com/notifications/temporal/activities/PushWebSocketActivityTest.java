package com.notifications.temporal.activities;

import com.notifications.temporal.activities.PushWebSocketActivity.PushCallback;
import io.vertx.core.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit test for PushWebSocketActivity.
 */
class PushWebSocketActivityTest {

    @Test
    @DisplayName("Pushes notification via callback with serialized payload")
    void pushesToConnectedSession() {
        List<String> pushed = new ArrayList<>();
        PushCallback push = (userId, message) -> {
            pushed.add(message);
            return Future.succeededFuture(true);
        };
        PushWebSocketActivity activity = new PushWebSocketActivity(push);

        String id = "11111111-1111-1111-1111-111111111111";
        boolean written = activity.pushNotification(id, "user-1", "Test Title", "Test Body",
            "2026-12-01T09:59:00Z", "2026-12-01T10:00:00Z");

        assertTrue(written);
        assertEquals(1, pushed.size());
        assertTrue(pushed.get(0).contains("Test Title"));
        assertTrue(pushed.get(0).contains("user-1"));
        assertTrue(pushed.get(0).contains("Test Body"));
        assertTrue(pushed.get(0).contains(id));
        assertTrue(pushed.get(0).contains("2026-12-01T09:59:00Z"));
    }

    @Test
    @DisplayName("Returns false when the write fails")
    void returnsFalseWhenWriteFails() {
        PushCallback push = (userId, message) -> Future.succeededFuture(false);
        PushWebSocketActivity activity = new PushWebSocketActivity(push);

        assertFalse(activity.pushNotification(
            "11111111-1111-1111-1111-111111111111", "user-1", "T", "B", null, null));
    }

    @Test
    @DisplayName("Does not throw when no push callback is set")
    void doesNotThrowWhenNoCallback() {
        PushWebSocketActivity activity = new PushWebSocketActivity(null);

        assertFalse(activity.pushNotification(
            "11111111-1111-1111-1111-111111111111", "user-1", "Test Title", "Test Body",
            "2026-12-01T10:00:00Z", "2026-12-01T10:00:00Z"));
    }
}
