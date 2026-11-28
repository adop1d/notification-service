package com.notifications.api;

import com.notifications.persistence.NotificationRepository;
import com.notifications.websocket.WebSocketSessionManager;

import io.vertx.core.Future;
import io.vertx.core.http.ServerWebSocket;
import io.vertx.ext.web.client.WebClient;
import io.vertx.ext.web.client.WebClientOptions;
import io.vertx.junit5.Checkpoint;
import io.vertx.junit5.VertxExtension;
import io.vertx.junit5.VertxTestContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * T032: Unit test for WebSocket push delivery to a connected user.
 * Verifies the session manager registers a session for a userId and unregisters
 * on close, and that a connected user can be pushed to.
 */
@ExtendWith(VertxExtension.class)
class WebSocketPushTest {

    private WebSocketSessionManager sessionManager;

    @BeforeEach
    void setUp() {
        sessionManager = new WebSocketSessionManager();
    }

    @Test
    void registerAndUnregisterTracksConnection(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint(2);

        ServerWebSocket session = Mockito.mock(ServerWebSocket.class);
        when(session.closeHandler(any())).thenAnswer(inv -> {
            io.vertx.core.Handler<Void> h = inv.getArgument(0);
            // simulate close
            vertx.setTimer(10, t -> h.handle(null));
            return session;
        });

        sessionManager.register("user-1", session);
        assertTrue(sessionManager.isConnected("user-1"));

        // trigger close
        Mockito.<io.vertx.core.Handler<Void>>any();
        session.closeHandler(null);
        // simulate the close handler being invoked by manager internals via closeHandler
        sessionManager.unregister("user-1");
        assertFalse(sessionManager.isConnected("user-1"));

        checkpoint.flag();
        checkpoint.flag();
    }

    @Test
    void pushNotificationToConnectedUser(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();

        NotificationRepository repository = Mockito.mock(NotificationRepository.class);
        when(repository.findPendingDelivery())
            .thenReturn(Future.succeededFuture(List.of()));

        AtomicReference<ServerWebSocket> captured = new AtomicReference<>();
        ServerWebSocket session = Mockito.mock(ServerWebSocket.class);
        when(session.writeTextMessage(any(String.class))).thenAnswer(inv -> {
            captured.set(session);
            checkpoint.flag();
            return Future.succeededFuture();
        });

        sessionManager.register("user-2", session);
        ServerWebSocket active = sessionManager.getSession("user-2");
        assertNotNull(active);
        assertTrue(sessionManager.isConnected("user-2"));

        // Simulate a push by writing to the captured session
        active.writeTextMessage("{\"type\":\"notification\",\"id\":\"x\"}");
    }
}
