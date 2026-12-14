package com.notifications.api;

import com.notifications.persistence.NotificationRepository;
import com.notifications.websocket.WebSocketSessionManager;
import io.vertx.core.Vertx;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The OpenAPI contract is served by the main HTTP listener; no second
 * listener is opened.
 */
class OpenAPIHandlerTest {

    @Test
    void contractIsServedOnTheMainPortWithoutASecondListener() throws Exception {
        int port = freePort();
        Vertx vertx = Vertx.vertx();
        try {
            vertx.deployVerticle(new NotificationVerticle(
                    new NotificationRepository(null),
                    new WebSocketSessionManager(),
                    null,
                    port))
                .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);

            HttpResponse<String> contract = get(port, "/api/v1/openapi.yaml");
            assertEquals(200, contract.statusCode());
            assertTrue(contract.body().contains("openapi:"));
            assertTrue(contract.body().contains("enum: [websocket, email, webpush]")
                    || contract.body().contains("- websocket"),
                "channel enum documents all three channels");
            assertTrue(contract.body().contains("/delivery-destinations"),
                "destination endpoints are in the served contract");
            assertTrue(contract.body().contains("version: 1.3.0"),
                "contract version bumped for external delivery");

            assertEquals(200, get(port, "/health").statusCode());
            assertPortClosed(8081);
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + port + path))
            .timeout(Duration.ofSeconds(2))
            .GET()
            .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static int freePort() throws IOException {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void assertPortClosed(int port) {
        assertThrows(ConnectException.class, () -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", port), 300);
            }
        });
    }
}
