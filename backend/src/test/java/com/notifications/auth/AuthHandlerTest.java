package com.notifications.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Bearer handling for REST and WebSocket upgrades: 401 before upgrade,
 * 403 on identity mismatch, 404 for another user's resource, and no
 * query-string tokens.
 */
class AuthHandlerTest {

    private static final String ISSUER = "https://securetoken.google.com/notifications-prod";
    private static final String AUDIENCE = "notifications-prod";

    private Vertx vertx;
    private HttpServer server;
    private int port;
    private RSAKey signingKey;
    private String aliceToken;

    @BeforeEach
    void setUp() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
        JWKSet jwks = new JWKSet(signingKey.toPublicJWK());
        TokenVerifier verifier = new TokenVerifier(ISSUER, AUDIENCE, jwks, Duration.ofSeconds(60));
        AuthHandler auth = new AuthHandler(verifier);
        aliceToken = token("alice");

        Router router = Router.router(vertx = Vertx.vertx());
        router.route().failureHandler(AuthHandler::handleFailure);

        router.get("/rest/self").handler(auth.rest()).handler(rc -> {
            AuthHandler.requireSelf(rc, rc.request().getParam("userId"));
            rc.response().setStatusCode(200)
                .end(AuthHandler.context(rc).subject());
        });

        router.get("/rest/:id").handler(auth.rest()).handler(rc -> {
            AuthHandler.requireRowOwner(rc, rc.pathParam("id"));
            rc.response().setStatusCode(200).end("ok");
        });

        router.get("/ws/notifications").handler(auth.websocket()).handler(rc -> {
            AuthHandler.requireSelf(rc, rc.request().getParam("userId"));
            rc.request().toWebSocket().onSuccess(io.vertx.core.http.ServerWebSocket::accept);
        });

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
    void missingBearerTokenIs401WithChallenge() throws Exception {
        HttpResponse<String> response = get("/rest/self?userId=alice");

        assertEquals(401, response.statusCode());
        assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElse(null));
    }

    @Test
    void invalidBearerTokenIs401WithChallenge() throws Exception {
        HttpResponse<String> response = get("/rest/self?userId=alice", "not-a-jwt");

        assertEquals(401, response.statusCode());
        assertEquals("Bearer", response.headers().firstValue("WWW-Authenticate").orElse(null));
    }

    @Test
    void tokenInQueryStringIsRejected() throws Exception {
        HttpResponse<String> response = get("/rest/self?userId=alice&token=" + aliceToken);

        assertEquals(401, response.statusCode());
    }

    @Test
    void matchingUserIdIsAllowed() throws Exception {
        HttpResponse<String> response = get("/rest/self?userId=alice", aliceToken);

        assertEquals(200, response.statusCode());
        assertEquals("alice", response.body());
    }

    @Test
    void mismatchedUserIdIs403() throws Exception {
        HttpResponse<String> response = get("/rest/self?userId=bob", aliceToken);

        assertEquals(403, response.statusCode());
    }

    @Test
    void anotherUsersResourceIs404() throws Exception {
        HttpResponse<String> response = get("/rest/carol", aliceToken);

        assertEquals(404, response.statusCode());
    }

    @Test
    void websocketWithoutBearerSubprotocolIs401BeforeUpgrade() {
        assertHandshakeStatus("/ws/notifications?userId=alice", 401);
    }

    @Test
    void websocketWithQueryTokenAndNoSubprotocolIs401() {
        assertHandshakeStatus("/ws/notifications?userId=alice&token=" + aliceToken, 401);
    }

    @Test
    void websocketWithBearerSubprotocolAndMatchingUserUpgrades() throws Exception {
        WebSocket socket = webSocket("/ws/notifications?userId=alice", aliceToken);

        socket.abort();
    }

    @Test
    void websocketWithBearerSubprotocolAndMismatchedUserIs403() {
        assertHandshakeStatus("/ws/notifications?userId=bob", aliceToken, 403);
    }

    private void assertHandshakeStatus(String path, int expected) {
        assertHandshakeStatus(path, null, expected);
    }

    private void assertHandshakeStatus(String path, String token, int expected) {
        WebSocketHandshakeException error = assertThrows(WebSocketHandshakeException.class, () -> {
            WebSocket.Builder builder = HttpClient.newHttpClient().newWebSocketBuilder();
            if (token != null) {
                builder.subprotocols("bearer", token);
            }
            try {
                builder.buildAsync(URI.create("ws://127.0.0.1:" + port + path),
                    new WebSocket.Listener() {}).get(5, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException e) {
                throw e.getCause();
            }
        });

        assertEquals(expected, error.getResponse().statusCode());
    }

    private WebSocket webSocket(String path, String token) throws Exception {
        try {
            return HttpClient.newHttpClient().newWebSocketBuilder()
                .subprotocols("bearer", token)
                .buildAsync(URI.create("ws://127.0.0.1:" + port + path), new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            throw (Exception) e.getCause();
        }
    }

    private HttpResponse<String> get(String path) throws Exception {
        return get(path, null);
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(5))
            .GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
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
}
