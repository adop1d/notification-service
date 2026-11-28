package com.notifications.websocket;

import io.vertx.core.http.ServerWebSocket;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * T032: Unit test for WebSocketSessionManager — register/unregister tracks
 * connection state per userId, and getSession/isConnected reflect active sessions.
 */
class WebSocketSessionManagerTest {

    @Test
    void registerThenIsConnectedTrue() {
        WebSocketSessionManager manager = new WebSocketSessionManager();
        ServerWebSocket session = mock(ServerWebSocket.class);

        manager.register("user-1", session);

        assertTrue(manager.isConnected("user-1"));
        assertSame(session, manager.getSession("user-1"));
    }

    @Test
    void unregisterThenIsConnectedFalse() {
        WebSocketSessionManager manager = new WebSocketSessionManager();
        ServerWebSocket session = mock(ServerWebSocket.class);

        manager.register("user-1", session);
        manager.unregister("user-1");

        assertFalse(manager.isConnected("user-1"));
        assertNull(manager.getSession("user-1"));
    }

    @Test
    void registeringSameUserReplacesSession() {
        WebSocketSessionManager manager = new WebSocketSessionManager();
        ServerWebSocket first = mock(ServerWebSocket.class);
        ServerWebSocket second = mock(ServerWebSocket.class);

        manager.register("user-1", first);
        manager.register("user-1", second);

        assertSame(second, manager.getSession("user-1"));
        assertEquals(1, manager.size());
    }

    @Test
    void allSessionsReturnsUnmodifiableView() {
        WebSocketSessionManager manager = new WebSocketSessionManager();
        manager.register("user-1", mock(ServerWebSocket.class));
        manager.register("user-2", mock(ServerWebSocket.class));

        Map<String, ServerWebSocket> all = manager.allSessions();
        assertEquals(2, all.size());
        assertThrows(UnsupportedOperationException.class, () -> all.put("user-3", null));
    }
}
