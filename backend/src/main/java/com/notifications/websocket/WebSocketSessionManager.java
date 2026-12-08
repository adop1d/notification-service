package com.notifications.websocket;

import com.notifications.observability.MetricsRegistry;
import com.notifications.persistence.WebSocketPresenceRepository;

import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.http.ServerWebSocket;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory mapping of userId -> active WebSocket session for this replica.
 * When a presence repository is configured it also publishes connection
 * ownership so a worker on any replica can decide whether to deliver.
 */
public class WebSocketSessionManager {

    private static final long HEARTBEAT_MS = 30_000;

    private final Map<String, ServerWebSocket> sessions = new ConcurrentHashMap<>();
    private final WebSocketPresenceRepository presence;
    private final String instanceId;
    private long heartbeatTimer = -1;

    public WebSocketSessionManager() {
        this(null, null, null);
    }

    public WebSocketSessionManager(Vertx vertx, WebSocketPresenceRepository presence,
                                   String instanceId) {
        this.presence = presence;
        this.instanceId = instanceId;
        if (vertx != null && presence != null && instanceId != null) {
            heartbeatTimer = vertx.setPeriodic(HEARTBEAT_MS, ignored -> heartbeat());
        }
    }

    /** Register a WebSocket session for a userId. Replaces any prior session. */
    public void register(String userId, ServerWebSocket session) {
        sessions.put(userId, session);
        session.closeHandler(v -> unregister(userId, session));
        MetricsRegistry.instance().setActiveWebSocketConnections(sessions.size());
        if (presence != null) {
            presence.connect(userId, instanceId)
                .onFailure(error -> System.err.println(
                    "Presence connect failed for " + userId + ": " + error.getMessage()));
        }
    }

    /** Remove the session only if it is still the registered one (safe on replacement). */
    private void unregister(String userId, ServerWebSocket session) {
        if (sessions.remove(userId, session) && presence != null) {
            presence.disconnect(userId, instanceId)
                .onFailure(error -> System.err.println(
                    "Presence disconnect failed for " + userId + ": " + error.getMessage()));
        }
        MetricsRegistry.instance().setActiveWebSocketConnections(sessions.size());
    }

    private void heartbeat() {
        for (String userId : sessions.keySet()) {
            presence.heartbeat(userId, instanceId)
                .onFailure(error -> System.err.println(
                    "Presence heartbeat failed for " + userId + ": " + error.getMessage()));
        }
    }

    public void close() {
        if (heartbeatTimer >= 0) {
            // The Vert.x timer is cancelled by the owning context on shutdown.
            heartbeatTimer = -1;
        }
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
