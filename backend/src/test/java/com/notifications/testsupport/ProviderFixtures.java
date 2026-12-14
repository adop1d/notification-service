package com.notifications.testsupport;

import com.notifications.delivery.ExternalDeliveryRequest;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Local HTTP stub that records provider requests and returns a scripted response.
 * Keeps provider tests off the network and makes request shape observable.
 */
public final class ProviderFixtures implements AutoCloseable {

    private final HttpServer server;
    private final List<Recording> recordings = new ArrayList<>();
    private final AtomicReference<Scripted> response =
        new AtomicReference<>(new Scripted(200, "{}"));

    private ProviderFixtures(HttpServer server) {
        this.server = server;
    }

    public static ProviderFixtures start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ProviderFixtures fixture = new ProviderFixtures(server);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> headers = new LinkedHashMap<>();
            exchange.getRequestHeaders().forEach((key, values) ->
                headers.put(key.toLowerCase(), String.join(",", values)));
            fixture.recordings.add(new Recording(exchange.getRequestMethod(),
                exchange.getRequestURI().getPath(), headers, body));
            Scripted scripted = fixture.response.get();
            byte[] payload = scripted.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(scripted.status(), payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });
        server.start();
        return fixture;
    }

    public String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/send";
    }

    public void respond(int status, String body) {
        response.set(new Scripted(status, body));
    }

    public List<Recording> recordings() {
        return recordings;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    public static ExternalDeliveryRequest emailRequest(UUID id) {
        return new ExternalDeliveryRequest(id, "user-1", "email", "alice@example.com",
            "Reminder <today>", "Line one\nLine two & more");
    }

    public static ExternalDeliveryRequest pushRequest(UUID id) {
        return new ExternalDeliveryRequest(id, "user-1", "webpush", "device-token",
            "Reminder", "Body text");
    }

    public record Recording(String method, String path, Map<String, String> headers, String body) {
        public String header(String name) {
            return headers.get(name.toLowerCase());
        }
    }

    private record Scripted(int status, String body) {
    }
}
