package com.notifications.persistence;

import com.notifications.api.NotificationVerticle;
import com.notifications.websocket.WebSocketSessionManager;
import com.zaxxer.hikari.HikariDataSource;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.ServerWebSocket;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.lang.reflect.Proxy;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class DeliveryCancelRaceTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notifications")
            .withUsername("notifications")
            .withPassword("notifications");

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private static HikariDataSource dataSource;
    private static NotificationRepository repository;
    private static WebSocketSessionManager sessionManager;
    private static Vertx vertx;
    private static int port;
    private static final AtomicInteger writes = new AtomicInteger();

    @BeforeAll
    static void startServer() throws Exception {
        dataSource = DataSourceFactory.create(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword(), null, 4, 1);
        DataSourceFactory.migrate(dataSource);
        repository = new NotificationRepository(dataSource);
        sessionManager = new WebSocketSessionManager();
        sessionManager.register("alice", recordingSocket());
        vertx = Vertx.vertx();
        port = freePort();
        await(vertx.deployVerticle(new NotificationVerticle(
            repository, sessionManager, null, port, 5)));
    }

    @AfterAll
    static void stopServer() {
        if (vertx != null) {
            vertx.close();
        }
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @BeforeEach
    void clearNotifications() throws Exception {
        writes.set(0);
        try (Connection conn = dataSource.getConnection();
             Statement statement = conn.createStatement()) {
            statement.execute("TRUNCATE TABLE notifications");
        }
    }

    @Test
    void cancelBeforeDeliveryWinsAndWritesNoFrame() throws Exception {
        UUID id = insert();

        assertEquals(204, delete(id));
        assertEquals("cancelled", await(repository.findById(id)).orElseThrow().status());
        assertFalse(await(repository.deliver(id, Instant.now())));
        assertEquals(0, writes.get());
    }

    @Test
    void cancelAfterDeliveryIsRejectedAndStatusStaysDelivered() throws Exception {
        UUID id = insert();
        await(repository.markSending(id));
        assertTrue(await(repository.deliver(id, Instant.now())));

        assertEquals(400, delete(id));
        assertEquals("delivered", await(repository.findById(id)).orElseThrow().status());
    }

    @Test
    void scheduleWithoutTemporalReturns503AndLeavesNoOrphan() throws Exception {
        int status = postSchedule("alice");

        assertEquals(503, status);
        assertTrue(await(repository.findByUserIdAndStatus("alice", null)).isEmpty());
    }

    private static UUID insert() {
        UUID id = UUID.randomUUID();
        await(repository.insert(id, "alice", "Title", "Body", Instant.now().plusSeconds(60),
            "websocket", "notification-" + id, null));
        return id;
    }

    private static int delete(UUID id) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/notifications/" + id))
            .DELETE()
            .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static int postSchedule(String userId) throws Exception {
        String body = "{\"userId\":\"" + userId + "\",\"title\":\"Title\",\"body\":\"Body\","
            + "\"scheduledAt\":\"" + Instant.now().plusSeconds(60) + "\","
            + "\"channel\":\"websocket\"}";
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/notifications"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static ServerWebSocket recordingSocket() {
        return (ServerWebSocket) Proxy.newProxyInstance(
            ServerWebSocket.class.getClassLoader(),
            new Class<?>[]{ServerWebSocket.class},
            (proxy, method, args) -> {
                if (method.getName().startsWith("write")) {
                    writes.incrementAndGet();
                }
                Class<?> returnType = method.getReturnType();
                if (returnType == Future.class) {
                    return Future.succeededFuture();
                }
                if (returnType == boolean.class) {
                    return false;
                }
                if (returnType == ServerWebSocket.class) {
                    return proxy;
                }
                return null;
            });
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static <T> T await(Future<T> future) {
        return future.toCompletionStage().toCompletableFuture().join();
    }
}
