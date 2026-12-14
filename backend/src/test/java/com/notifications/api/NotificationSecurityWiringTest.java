package com.notifications.api;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.notifications.auth.AuthHandler;
import com.notifications.auth.TokenVerifier;
import com.notifications.persistence.NotificationRepository;
import com.notifications.ratelimit.TokenBucketRateLimiter;
import com.notifications.websocket.WebSocketSessionManager;
import io.vertx.core.Vertx;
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
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The API verticle, not a hand-built router, must enforce bearer auth, the
 * origin allowlist, per-identity limits, and the ownership matrix.
 */
class NotificationSecurityWiringTest {

    private static final String ISSUER = "https://securetoken.google.com/notifications-prod";
    private static final String AUDIENCE = "notifications-prod";
    private static final String ORIGIN = "https://app.staging.example.com";

    private Vertx vertx;
    private int port;
    private RSAKey signingKey;
    private String aliceToken;

    @BeforeEach
    void setUp() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
        TokenVerifier verifier = new TokenVerifier(ISSUER, AUDIENCE,
            new JWKSet(signingKey.toPublicJWK()), Duration.ofSeconds(60));
        aliceToken = token("alice");

        vertx = Vertx.vertx();
        port = freePort();
        vertx.deployVerticle(new NotificationVerticle(
                new NotificationRepository(null),
                new WebSocketSessionManager(),
                null,
                port,
                5,
                new AuthHandler(verifier),
                new CorsPolicy(List.of(ORIGIN)),
                new TokenBucketRateLimiter(2, 100, 2, 2),
                null))
            .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void restRequestWithoutBearerIs401BeforeAnyQueryRuns() throws Exception {
        HttpResponse<String> response = get("/api/v1/notifications?userId=alice", null, null);

        assertEquals(401, response.statusCode());
        assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElse(null));
        assertEquals("max-age=31536000; includeSubDomains",
            response.headers().firstValue("Strict-Transport-Security").orElse(null));
    }

    @Test
    void foreignUserIs403() throws Exception {
        HttpResponse<String> response = get("/api/v1/notifications?userId=bob", aliceToken, null);

        assertEquals(403, response.statusCode());
    }

    @Test
    void allowedOriginGetsCorsHeadersEvenOn401() throws Exception {
        HttpResponse<String> response = get("/api/v1/notifications?userId=alice", null, ORIGIN);

        assertEquals(401, response.statusCode());
        assertEquals(ORIGIN,
            response.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
    }

    @Test
    void websocketFromUnlistedOriginIs403BeforeUpgrade() {
        WebSocketHandshakeException error = assertThrows(WebSocketHandshakeException.class,
            () -> webSocket("https://evil.example"));

        assertEquals(403, error.getResponse().statusCode());
    }

    @Test
    void burstIsEnforcedWithRetryAfter() throws Exception {
        assertEquals(false, get("/api/v1/notifications?userId=alice", aliceToken, ORIGIN)
            .statusCode() == 429);
        assertEquals(false, get("/api/v1/notifications?userId=alice", aliceToken, ORIGIN)
            .statusCode() == 429);

        HttpResponse<String> limited =
            get("/api/v1/notifications?userId=alice", aliceToken, ORIGIN);

        assertEquals(429, limited.statusCode());
        long retryAfter = Long.parseLong(
            limited.headers().firstValue("Retry-After").orElseThrow());
        assertTrue(retryAfter >= 1 && retryAfter <= 60);
    }

    @Test
    void externalChannelWithoutActiveProviderIsRejected() throws Exception {
        String body = "{\"userId\":\"alice\",\"title\":\"hi\",\"body\":\"there\","
            + "\"scheduledAt\":\"" + Instant.now().plusSeconds(60) + "\",\"channel\":\"email\"}";

        HttpResponse<String> response = post("/api/v1/notifications", aliceToken, body);

        assertEquals(400, response.statusCode());
        assertTrue(response.body().contains("channel_not_active"), response.body());
    }

    @Test
    void availableChannelsFollowTheActiveProvider() {
        assertEquals(java.util.List.of(), NotificationVerticle.availableChannels("none"));
        assertEquals(java.util.List.of("email"), NotificationVerticle.availableChannels("resend"));
        assertEquals(java.util.List.of("webpush"), NotificationVerticle.availableChannels("fcm"));
    }

    @Test
    void destinationEndpointsRequireBearer() throws Exception {
        assertEquals(401,
            get("/api/v1/delivery-destinations?userId=alice", null, null).statusCode());
    }

    @Test
    void foreignUserCannotReadDestinations() throws Exception {
        assertEquals(403,
            get("/api/v1/delivery-destinations?userId=bob", aliceToken, null).statusCode());
    }

    private HttpResponse<String> post(String path, String token, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(builder.build(),
            HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path, String token, String origin) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(5))
            .GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (origin != null) {
            builder.header("Origin", origin);
        }
        return HttpClient.newHttpClient().send(builder.build(),
            HttpResponse.BodyHandlers.ofString());
    }

    private WebSocket webSocket(String origin) throws Exception {
        try {
            return HttpClient.newHttpClient().newWebSocketBuilder()
                .header("Origin", origin)
                .subprotocols("bearer", aliceToken)
                .buildAsync(URI.create("ws://127.0.0.1:" + port
                    + "/ws/notifications?userId=alice"), new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw (Exception) e.getCause();
        }
    }

    private String token(String subject) throws Exception {
        SignedJWT jwt = new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
            new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .issueTime(Date.from(Instant.now().minusSeconds(5)))
                .notBeforeTime(Date.from(Instant.now().minusSeconds(5)))
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .build());
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }

    private static int freePort() throws Exception {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
