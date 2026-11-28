package com.notifications.temporal.activities;

import com.notifications.temporal.activities.PushWebSocketActivity.PushCallback;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T009: Unit test for PushWebSocketActivity.
 * Verifies activity pushes notification to WebSocket session via push callback.
 */
class PushWebSocketActivityTest {

    @Test
    @DisplayName("Pushes notification via callback with serialized payload")
    void pushesToConnectedSession() {
        List<String> pushed = new ArrayList<>();
        PushCallback push = (userId, message) -> pushed.add(message);
        PushWebSocketActivity activity = new PushWebSocketActivity(push);

        activity.pushNotification("user-1", "Test Title", "Test Body", "2026-12-01T10:00:00Z");

        assertEquals(1, pushed.size(),
            "Should push exactly one message to connected session");
        assertTrue(pushed.get(0).contains("Test Title"),
            "Pushed message should contain the notification title");
        assertTrue(pushed.get(0).contains("user-1"),
            "Pushed message should contain the user id");
        assertTrue(pushed.get(0).contains("Test Body"),
            "Pushed message should contain the notification body");
    }

    @Test
    @DisplayName("Does not throw when no push callback is set")
    void doesNotThrowWhenNoCallback() {
        PushWebSocketActivity activity = new PushWebSocketActivity(null);

        // Should not throw even when no callback
        assertDoesNotThrow(() ->
            activity.pushNotification("user-1", "Test Title", "Test Body", "2026-12-01T10:00:00Z"),
            "Push with no callback should not throw");
    }
}
