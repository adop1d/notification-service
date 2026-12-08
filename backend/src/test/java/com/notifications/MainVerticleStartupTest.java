package com.notifications;

import com.notifications.config.AppConfig;
import com.notifications.config.ConfigurationException;
import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.temporal.client.WorkflowClient;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * User Story 2: config is read before any listener, the platform port is
 * honored, roles decide whether HTTP starts, and shutdown is bounded.
 */
class MainVerticleStartupTest {

    @Test
    void missingProductionConfigurationFailsBeforeOpeningThePort() throws Exception {
        int port = freePort();
        Map<String, String> env = new HashMap<>();
        env.put("APP_ENV", "production");
        env.put("HTTP_PORT", String.valueOf(port));

        Vertx vertx = Vertx.vertx();
        try {
            Exception failure = assertThrows(Exception.class, () ->
                vertx.deployVerticle(apiVerticle(env))
                    .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS));
            assertTrue(rootMessage(failure).contains("Invalid configuration for APP_ENV=production"));
            assertPortClosed(port);
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void apiRoleHonorsHttpPort() throws Exception {
        int port = freePort();
        Map<String, String> env = localEnv();
        env.put("SERVICE_ROLE", "api");
        env.put("HTTP_PORT", String.valueOf(port));

        Vertx vertx = Vertx.vertx();
        try {
            String deployment = vertx.deployVerticle(apiVerticle(env))
                .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertTrue(deployment != null);
            assertEquals(200, get(port, "/health").statusCode());
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void portVariableIsUsedWhenHttpPortIsAbsent() throws Exception {
        int port = freePort();
        Map<String, String> env = localEnv();
        env.put("SERVICE_ROLE", "api");
        env.put("PORT", String.valueOf(port));

        Vertx vertx = Vertx.vertx();
        try {
            vertx.deployVerticle(apiVerticle(env))
                .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertEquals(200, get(port, "/health").statusCode());
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void workerRoleDoesNotOpenAnHttpListener() throws Exception {
        int port = freePort();
        Map<String, String> env = localEnv();
        env.put("SERVICE_ROLE", "worker");
        env.put("HTTP_PORT", String.valueOf(port));

        Vertx vertx = Vertx.vertx();
        try {
            vertx.deployVerticle(apiVerticle(env))
                .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertPortClosed(port);
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void shutdownClosesTheListenerWithinTheConfiguredGraceSeconds() throws Exception {
        int port = freePort();
        Map<String, String> env = localEnv();
        env.put("SERVICE_ROLE", "api");
        env.put("HTTP_PORT", String.valueOf(port));
        env.put("SHUTDOWN_GRACE_SECONDS", "2");

        Vertx vertx = Vertx.vertx();
        try {
            vertx.deployVerticle(apiVerticle(env))
                .toCompletionStage().toCompletableFuture().get(5, TimeUnit.SECONDS);
            assertEquals(200, get(port, "/health").statusCode());

            long started = System.nanoTime();
            vertx.close().toCompletionStage().toCompletableFuture().get(2, TimeUnit.SECONDS);
            long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

            assertTrue(elapsedMillis < 2_000, "shutdown took " + elapsedMillis + "ms");
            assertPortClosed(port);
        } finally {
            vertx.close().toCompletionStage().toCompletableFuture().get(2, TimeUnit.SECONDS);
        }
    }

    private static MainVerticle apiVerticle(Map<String, String> env) {
        return new MainVerticle(env) {
            @Override
            protected Future<WorkflowClient> connectTemporal(AppConfig config) {
                return Future.succeededFuture(null);
            }

            @Override
            protected DataSource createDataSource(AppConfig config) {
                return null;
            }
        };
    }

    private static Map<String, String> localEnv() {
        Map<String, String> env = new HashMap<>();
        env.put("APP_ENV", "local");
        env.put("AUTH_MODE", "disabled");
        env.put("DELIVERY_TRANSPORT", "inmemory");
        return env;
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
        HttpRequest request = HttpRequest.newBuilder()
            .uri(java.net.URI.create("http://127.0.0.1:" + port + path))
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

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? "" : current.getMessage();
    }
}
