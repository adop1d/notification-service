package com.notifications.ratelimit;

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
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Per-identity and per-IP token buckets: an exhausted identity must not
 * exhaust another identity behind the same IP, and rejections must carry
 * Retry-After before the WebSocket upgrade.
 */
class TokenBucketRateLimiterTest {

    private Vertx vertx;
    private HttpServer server;
    private int port;

    @BeforeEach
    void setUp() throws Exception {
        vertx = Vertx.vertx();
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
    void burstIsAllowedThenDeniedWithRetryAfter() {
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(60, 1000, 3, 10);

        assertTrue(limiter.allow("alice", "203.0.113.1").allowed());
        assertTrue(limiter.allow("alice", "203.0.113.1").allowed());
        assertTrue(limiter.allow("alice", "203.0.113.1").allowed());

        RateLimitDecision denied = limiter.allow("alice", "203.0.113.1");
        assertFalse(denied.allowed());
        assertTrue(denied.retryAfterSeconds() >= 1 && denied.retryAfterSeconds() <= 60);
    }

    @Test
    void exhaustedIdentityDoesNotBlockAnotherIdentityBehindSameIp() {
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(60, 1000, 2, 10);

        assertTrue(limiter.allow("alice", "203.0.113.1").allowed());
        assertTrue(limiter.allow("alice", "203.0.113.1").allowed());
        assertFalse(limiter.allow("alice", "203.0.113.1").allowed());

        assertTrue(limiter.allow("bob", "203.0.113.1").allowed());
    }

    @Test
    void ipBucketIsSharedAcrossIdentities() {
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(60, 2, 10, 10);

        assertTrue(limiter.allow("alice", "203.0.113.1").allowed());
        assertTrue(limiter.allow("bob", "203.0.113.1").allowed());

        RateLimitDecision denied = limiter.allow("carol", "203.0.113.1");
        assertFalse(denied.allowed());
        assertTrue(denied.retryAfterSeconds() >= 1);
    }

    @Test
    void restRejectionIs429WithRetryAfter() throws Exception {
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(60, 1000, 1, 10);
        startRestServer(limiter);

        assertEquals(200, get("/rest", "alice", "203.0.113.1").statusCode());

        HttpResponse<String> denied = get("/rest", "alice", "203.0.113.1");
        assertEquals(429, denied.statusCode());
        assertTrue(Long.parseLong(denied.headers().firstValue("Retry-After").orElse("0")) >= 1);
    }

    @Test
    void websocketHandshakeIsRefusedWith429WhenExhausted() throws Exception {
        TokenBucketRateLimiter limiter = new TokenBucketRateLimiter(60, 1000, 20, 1);
        startWebSocketServer(limiter);

        WebSocket socket = HttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws"), new WebSocket.Listener() {})
            .get(5, TimeUnit.SECONDS);
        socket.abort();

        WebSocketHandshakeException error = assertThrows(WebSocketHandshakeException.class,
            () -> webSocket(port));
        assertEquals(429, error.getResponse().statusCode());
        assertTrue(error.getResponse().headers().firstValue("Retry-After").isPresent());
    }

    private void startRestServer(TokenBucketRateLimiter limiter) throws Exception {
        Router router = Router.router(vertx);
        router.get("/rest").handler(rc -> TokenBucketRateLimiter.enforce(rc,
            limiter.allow(rc.request().getHeader("X-Identity"), rc.request().getHeader("X-Client-IP"))));
        router.get("/rest").handler(rc -> rc.response().setStatusCode(200).end("ok"));
        server = vertx.createHttpServer().requestHandler(router);
        port = server.listen(0).toCompletionStage().toCompletableFuture()
            .get(5, TimeUnit.SECONDS).actualPort();
    }

    private void startWebSocketServer(TokenBucketRateLimiter limiter) throws Exception {
        Router router = Router.router(vertx);
        router.get("/ws").handler(rc -> TokenBucketRateLimiter.enforce(rc,
            limiter.allowWebSocketHandshake("alice", rc.request().remoteAddress().host())));
        router.get("/ws").handler(rc -> rc.request().toWebSocket().onSuccess(io.vertx.core.http.ServerWebSocket::accept));
        server = vertx.createHttpServer().requestHandler(router);
        port = server.listen(0).toCompletionStage().toCompletableFuture()
            .get(5, TimeUnit.SECONDS).actualPort();
    }

    private HttpResponse<String> get(String path, String identity, String ip) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(5))
            .header("X-Identity", identity)
            .header("X-Client-IP", ip)
            .GET()
            .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private WebSocket webSocket(int port) throws Exception {
        try {
            return HttpClient.newHttpClient().newWebSocketBuilder()
                .buildAsync(URI.create("ws://127.0.0.1:" + port + "/ws"), new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw (Exception) e.getCause();
        }
    }
}
