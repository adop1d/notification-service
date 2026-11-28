package com.notifications.temporal.activities;

import com.notifications.websocket.WebSocketSessionManager;

/**
 * Verifies whether a user currently has an active WebSocket connection
 * via WebSocketSessionManager (or Redis pub/sub fallback in production).
 */
public class CheckConnectionActivity implements CheckConnectionActivityIntf {

    private final WebSocketSessionManager sessionManager;

    public CheckConnectionActivity(WebSocketSessionManager sessionManager) {
        this.sessionManager = sessionManager;
    }

    public boolean checkConnection(String userId) {
        return sessionManager != null && sessionManager.isConnected(userId);
    }
}
