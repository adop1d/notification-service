package com.notifications.websocket;

import com.notifications.observability.MetricsRegistry;
import io.vertx.core.Handler;
import io.vertx.core.http.ServerWebSocket;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory mapping of userId -> active WebSocket session.
 * Used for real-time push delivery and connection checks.
 */
public class WebSocketSessionManager {

    private final Map<String, ServerWebSocket> sessions = new ConcurrentHashMap<>();

    /** Register a WebSocket session for a userId. Replaces any prior session. */
    public void register(String userId, ServerWebSocket session) {
        sessions.put(userId, session);
        session.closeHandler(v -> unregister(userId, session));
        MetricsRegistry.instance().setActiveWebSocketConnections(sessions.size());
    }

    /** Remove the session only if it is still the registered one (safe on replacement). */
    private void unregister(String userId, ServerWebSocket session) {
        sessions.remove(userId, session);
        MetricsRegistry.instance().setActiveWebSocketConnections(sessions.size());
    }

    /** Return the active session for a userId, or null if not connected. */
    public ServerWebSocket getSession(String userId) {
        return sessions.get(userId);
    }

    /** Return true if the user currently has an active WebSocket session. */
    public boolean isConnected(String userId) {
        return sessions.containsKey(userId);
    }

    /** Return an unmodifiable view of all active sessions. */
    public Map<String, ServerWebSocket> allSessions() {
        return Collections.unmodifiableMap(sessions);
    }

    /** Handler factory: registers a session on open, unregisters on close. */
    public Handler<ServerWebSocket> sessionHandler(String userId) {
        return session -> register(userId, session);
    }

    public int size() {
        return sessions.size();
    }
}
