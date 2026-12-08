package com.notifications.api;

import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The same CORS allowlist gates REST preflight/flight and the WebSocket
 * Origin header; Retry-After must be readable by browser clients.
 */
class CorsOriginTest {

    private static final String ALLOWED = "https://app.staging.example.com";
    private static final String UNLISTED = "https://evil.example";

    private Vertx vertx;
    private HttpServer server;
    private int port;

    @BeforeEach
    void setUp() throws Exception {
        vertx = Vertx.vertx();
        CorsPolicy policy = new CorsPolicy(List.of(ALLOWED), false);

        Router router = Router.router(vertx);
        router.route().handler(policy.rest());
        router.get("/api/v1/notifications").handler(rc -> rc.response().setStatusCode(200).end("[]"));
        router.get("/ws/notifications").handler(policy.websocket())
            .handler(rc -> rc.request().toWebSocket().onSuccess(io.vertx.core.http.ServerWebSocket::accept));

        server = vertx.createHttpServer().requestHandler(router);
        port = server.listen(0).toCompletionStage().toCompletableFuture()
            .get(5, TimeUnit.SECONDS).actualPort();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (server != null) {
            server.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void allowedOriginPreflightSucceedsWithAuthHeadersAndRetryAfterExposed() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/notifications"))
            .timeout(Duration.ofSeconds(5))
            .header("Origin", ALLOWED)
            .header("Access-Control-Request-Method", "POST")
            .header("Access-Control-Request-Headers", "authorization,content-type,idempotency-key")
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .build();

        HttpResponse<String> response = HttpClient.newHttpClient()
            .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(204, response.statusCode());
        assertEquals(ALLOWED, response.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
        String allowedHeaders = response.headers()
            .firstValue("Access-Control-Allow-Headers").orElse("").toLowerCase();
        assertTrue(allowedHeaders.contains("authorization"));
        assertTrue(allowedHeaders.contains("content-type"));
        assertTrue(allowedHeaders.contains("idempotency-key"));
        assertEquals("Retry-After", response.headers()
            .firstValue("Access-Control-Expose-Headers").orElse(null));
    }

    @Test
    void unlistedRestOriginIsRejected() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/notifications"))
            .timeout(Duration.ofSeconds(5))
            .header("Origin", UNLISTED)
            .GET()
            .build();

        HttpResponse<String> response = HttpClient.newHttpClient()
            .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(403, response.statusCode());
    }

    @Test
    void allowedRestOriginGetsCorsHeaders() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + "/api/v1/notifications"))
            .timeout(Duration.ofSeconds(5))
            .header("Origin", ALLOWED)
            .GET()
            .build();

        HttpResponse<String> response = HttpClient.newHttpClient()
            .send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        assertEquals(ALLOWED, response.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
    }

    @Test
    void unlistedWebSocketOriginIs403BeforeUpgrade() {
        WebSocketHandshakeException error = assertThrows(WebSocketHandshakeException.class,
            () -> webSocket(UNLISTED));

        assertEquals(403, error.getResponse().statusCode());
    }

    @Test
    void missingWebSocketOriginUpgradesForNonBrowserClients() throws Exception {
        WebSocket socket = webSocket(null);

        socket.abort();
    }

    @Test
    void allowedWebSocketOriginUpgrades() throws Exception {
        WebSocket socket = HttpClient.newHttpClient().newWebSocketBuilder()
            .header("Origin", ALLOWED)
            .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/notifications"), new WebSocket.Listener() {})
            .get(5, TimeUnit.SECONDS);

        socket.abort();
    }

    private WebSocket webSocket(String origin) throws Exception {
        try {
            WebSocket.Builder builder = HttpClient.newHttpClient().newWebSocketBuilder();
            if (origin != null) {
                builder.header("Origin", origin);
            }
            return builder
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws/notifications"), new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw (Exception) e.getCause();
        }
    }
}
