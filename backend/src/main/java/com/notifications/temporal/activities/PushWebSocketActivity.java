package com.notifications.temporal.activities;

/**
 * Pushes a notification to a connected WebSocket client session.
 * In production this invokes the Vert.x WebSocket server to push to the client session.
 */
public class PushWebSocketActivity {

    public void pushNotification(String userId, String title, String body, String deliveredAt) {
        // The actual WebSocket push is orchestrated by the workflow caller via the
        // WebSocketSessionManager; this activity records the push intent.
        System.out.println("Pushing notification to user " + userId + ": " + title);
    }
}
