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
        "src/main/resources/contracts/openapi.yaml";

    private final String contractPath;

    public OpenAPIHandler() {
        this.contractPath = System.getenv(CONTRACT_PATH_ENV);
        if (this.contractPath == null || this.contractPath.isBlank()) {
            this.contractPath = DEFAULT_CONTRACT_PATH;
        }
    }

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
            if (!Files.exists(path)) {
                // Fallback to classpath resource
                var url = getClass().getClassLoader().getResource("contracts/openapi.yaml");
                if (url != null) {
                    res.end(Buffer.buffer(Files.readAllBytes(Paths.get(url.toURI()))));
                } else {
                    res.setStatusCode(404).end("OpenAPI contract not found");
                }
                return;
            }
            byte[] content = Files.readAllBytes(path);
            res.end(Buffer.buffer(content));
        } catch (Exception e) {
            res.setStatusCode(500).end("Failed to read OpenAPI contract: " + e.getMessage());
        }
    }
}
