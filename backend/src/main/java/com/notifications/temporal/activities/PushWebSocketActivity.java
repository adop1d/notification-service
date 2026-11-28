package com.notifications.temporal.activities;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Pushes a notification to a connected WebSocket client session via a push callback
 * wired by the caller (MainVerticle) to WebSocketSessionManager.
 */
public class PushWebSocketActivity implements PushWebSocketActivityIntf {

    private final PushCallback push;
    private final ObjectMapper mapper = new ObjectMapper();

    @FunctionalInterface
    public interface PushCallback {
        void push(String userId, String message);
    }

    public PushWebSocketActivity(PushCallback push) {
        this.push = push;
    }

    public void pushNotification(String userId, String title, String body, String deliveredAt) {
        if (push == null) {
            System.out.println("No push callback available; skipping push to " + userId);
            return;
        }
        try {
            String payload = mapper.writeValueAsString(java.util.Map.of(
                "userId", userId,
                "title", title,
                "body", body,
                "deliveredAt", deliveredAt
            ));
            push.push(userId, payload);
            System.out.println("Pushed notification to user " + userId + ": " + title);
        } catch (Exception e) {
            System.err.println("Failed to serialize push for user " + userId + ": " + e.getMessage());
        }
    }
}
