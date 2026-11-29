package com.notifications.api;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Promise;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.StaticHandler;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Serves the OpenAPI 3 contract from contracts/openapi.yaml at /api/v1/openapi.yaml.
 * Reads the contract file from the classpath / file system at runtime.
 */
public class OpenAPIHandler extends AbstractVerticle {

    private static final String CONTRACT_PATH_ENV = "OPENAPI_CONTRACT_PATH";
    private static final String DEFAULT_CONTRACT_PATH =
        "specs/002-add-temporal-durable-delivery/contracts/openapi.yaml";

    private final String contractPath =
        (System.getenv(CONTRACT_PATH_ENV) != null && !System.getenv(CONTRACT_PATH_ENV).isBlank())
            ? System.getenv(CONTRACT_PATH_ENV)
            : DEFAULT_CONTRACT_PATH;

    public OpenAPIHandler() {}
    @Override
    public void start(Promise<Void> startPromise) {
        vertx.createHttpServer()
            .requestHandler(req -> {
                String path = req.path();
                if ("/api/v1/openapi.yaml".equals(path) || "/openapi.yaml".equals(path)) {
                    serveContract(req);
                } else {
                    req.response().setStatusCode(404).end();
                }
            })
            .listen(8081, ar -> {
                if (ar.succeeded()) {
                    startPromise.complete();
                    System.out.println("OpenAPI handler listening on port 8081");
                } else {
                    startPromise.fail(ar.cause());
                }
            });
    }

    private void serveContract(io.vertx.core.http.HttpServerRequest req) {
        HttpServerResponse res = req.response();
        res.putHeader("Content-Type", "application/yaml");
        try {
            Path path = Paths.get(contractPath);
            if (Files.exists(path)) {
                res.end(Buffer.buffer(Files.readAllBytes(path)));
                return;
            }
            // Fallback to classpath resource (works inside the shaded jar).
            try (var in = getClass().getClassLoader()
                .getResourceAsStream("contracts/openapi.yaml")) {
                if (in == null) {
                    res.setStatusCode(404).end("OpenAPI contract not found");
                    return;
                }
                res.end(Buffer.buffer(in.readAllBytes()));
            }
        } catch (Exception e) {
            res.setStatusCode(500).end("Failed to read OpenAPI contract: " + e.getMessage());
        }
    }
}
