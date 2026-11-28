package com.notifications.temporal.activities;

import com.notifications.websocket.WebSocketSessionManager;
import io.vertx.core.http.ServerWebSocket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T008: Unit test for CheckConnectionActivity.
 * Verifies activity checks WebSocketSessionManager for an active session
 * for the given userId; returns connected/disconnected status.
 */
class CheckConnectionActivityTest {

    /** Creates a no-op ServerWebSocket stub via dynamic proxy. */
    private static ServerWebSocket stubSession() {
        return (ServerWebSocket) Proxy.newProxyInstance(
            ServerWebSocket.class.getClassLoader(),
            new Class<?>[]{ServerWebSocket.class},
            (proxy, method, args) -> {
                Class<?> returnType = method.getReturnType();
                if (returnType == void.class) return null;
                if (returnType == boolean.class || returnType == Boolean.class) return false;
                if (returnType == ServerWebSocket.class) return proxy;
                return null;
            }
        );
    }

    @Test
    @DisplayName("Returns false when user has no active session")
    void returnsFalseWhenDisconnected() {
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        CheckConnectionActivity activity = new CheckConnectionActivity(sessionManager);
        assertFalse(activity.checkConnection("user-1"),
            "User with no session should be reported as disconnected");
    }

    @Test
    @DisplayName("Returns true when user has an active session")
    void returnsTrueWhenConnected() {
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        sessionManager.register("user-1", stubSession());

        CheckConnectionActivity activity = new CheckConnectionActivity(sessionManager);
        assertTrue(activity.checkConnection("user-1"),
            "User with registered session should be reported as connected");
    }
}
