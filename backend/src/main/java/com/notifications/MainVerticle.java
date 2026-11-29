package com.notifications;

import com.notifications.api.NotificationVerticle;
import com.notifications.api.OpenAPIHandler;
import com.notifications.concurrency.NotificationLockRegistry;
import com.notifications.persistence.NotificationRepository;
import com.notifications.temporal.NotificationDeliveryWorkflowImpl;
import com.notifications.temporal.activities.*;
import com.notifications.websocket.WebSocketSessionManager;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;

import io.temporal.client.WorkflowClient;
import io.temporal.serviceclient.RpcRetryOptions;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;

import java.time.Duration;

/**
 * Vert.x entry point. Deploys the NotificationVerticle (HTTP server) and starts
 * a Temporal worker so Temporal SDK calls never run on the Vert.x event loop.
 *
 * Fail-fast: if the Temporal server is unavailable at startup, the process
 * exits with a non-zero code — no silent best-effort mode. Durable
 * orchestration requires Temporal to be operational.
 */
public class MainVerticle extends AbstractVerticle {

    @Override
    public void start(Promise<Void> startPromise) {
        // Resolve configuration first so activity dependencies can be built below.
        String temporalAddress = System.getenv("TEMPORAL_ADDRESS");
        if (temporalAddress == null || temporalAddress.isBlank()) {
            temporalAddress = "localhost:7233";
        }
        String postgresUrl = System.getenv("POSTGRES_URL");
        String postgresUser = System.getenv("POSTGRES_USER");
        String postgresPassword = System.getenv("POSTGRES_PASSWORD");
        if (postgresUrl == null) postgresUrl = "jdbc:postgresql://localhost:5432/notifications";
        if (postgresUser == null) postgresUser = "notifications";
        if (postgresPassword == null) postgresPassword = "notifications";

        WorkflowServiceStubs serviceStubs;
        try {
            WorkflowServiceStubsOptions.Builder stubsOpts =
                WorkflowServiceStubsOptions.newBuilder()
                    .setTarget(temporalAddress)
                    // Keep schedule requests fast when Temporal is down; the
                    // default retry window is 60s.
                    .setRpcTimeout(Duration.ofSeconds(5))
                    .setRpcRetryOptions(
                        RpcRetryOptions.newBuilder()
                            .setExpiration(Duration.ofSeconds(5))
                            .build());
            serviceStubs = WorkflowServiceStubs.newServiceStubs(stubsOpts.build());
        } catch (Exception e) {
            startPromise.fail("Temporal server unavailable at " + temporalAddress
                + " — durable orchestration requires Temporal. Start Temporal and retry: " + e.getMessage());
            return;
        }

        // newServiceStubs is lazy; connect eagerly so an unreachable Temporal
        // fails startup instead of surfacing on the first schedule request.
        // connect() blocks, so it must run on a worker thread, never the event loop.
        final String address = temporalAddress;
        final String dbUrl = postgresUrl;
        final String dbUser = postgresUser;
        final String dbPassword = postgresPassword;
        vertx.executeBlocking(() -> {
            serviceStubs.connect(Duration.ofSeconds(5));
            return null;
        }).onComplete(connectAr -> {
            if (connectAr.failed()) {
                startPromise.fail("Temporal server unavailable at " + address
                    + " — durable orchestration requires Temporal. Start Temporal and retry: "
                    + connectAr.cause().getMessage());
                return;
            }
            startWithTemporal(serviceStubs, dbUrl, dbUser, dbPassword,
                address, startPromise);
        });
    }

    private void startWithTemporal(WorkflowServiceStubs serviceStubs,
                                   String postgresUrl, String postgresUser,
                                   String postgresPassword, String temporalAddress,
                                   Promise<Void> startPromise) {
        WorkflowClient workflowClient = WorkflowClient.newInstance(serviceStubs);
        WorkerFactory workerFactory = WorkerFactory.newInstance(workflowClient);

        // Shared dependencies injected into activities so they can access
        // WebSocket sessions, PostgreSQL persistence and the cancel/push lock.
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        NotificationRepository repository = new NotificationRepository(
            postgresUrl, postgresUser, postgresPassword
        );
        NotificationLockRegistry lockRegistry = new NotificationLockRegistry();

        // Dedicated worker so Temporal SDK blocking calls don't block the event loop.
        Worker workflowWorker = workerFactory.newWorker("notification-delivery-task-queue");

        workflowWorker.registerWorkflowImplementationTypes(NotificationDeliveryWorkflowImpl.class);
        workflowWorker.registerActivitiesImplementations(
            new CheckConnectionActivity(sessionManager),
            new PushWebSocketActivity((userId, message) -> {
                io.vertx.core.http.ServerWebSocket session = sessionManager.getSession(userId);
                if (session == null) {
                    return Future.succeededFuture(false);
                }
                Promise<Boolean> written = Promise.promise();
                vertx.runOnContext(v -> {
                    try {
                        session.writeTextMessage(message, ar -> {
                            if (ar.succeeded()) {
                                written.complete(true);
                            } else {
                                written.fail(ar.cause());
                            }
                        });
                    } catch (Exception e) {
                        written.fail(e);
                    }
                });
                return written.future();
            }, repository, lockRegistry),
            new PersistDeliveryActivity(repository),
            new RetryWithBackoffActivity(initialBackoffMs())
        );

        try {
            workerFactory.start();
        } catch (Exception e) {
            startPromise.fail("Failed to start Temporal worker: " + e.getMessage());
            return;
        }
        System.out.println("Temporal worker connected to " + temporalAddress);

        // Deploy the API verticle (owns the HTTP server) and the OpenAPI contract server.
        NotificationVerticle apiVerticle = new NotificationVerticle(
            repository, sessionManager, workflowClient, lockRegistry
        );
        Future<String> apiDeploy = vertx.deployVerticle(apiVerticle);
        Future<String> openApiDeploy = vertx.deployVerticle(new OpenAPIHandler());
        Future.all(apiDeploy, openApiDeploy).onComplete(ar -> {
            if (ar.succeeded()) {
                startPromise.complete();
                System.out.println("NotificationVerticle HTTP server started");
            } else {
                startPromise.fail(ar.cause());
            }
        });
    }

    private static long initialBackoffMs() {
        String raw = System.getenv("RETRY_INITIAL_BACKOFF_MS");
        if (raw == null || raw.isBlank()) {
            return 1_000;
        }
        try {
            return Math.max(1, Long.parseLong(raw));
        } catch (NumberFormatException e) {
            return 1_000;
        }
    }

    public static void main(String[] args) {
        Vertx vertx = Vertx.vertx();
        vertx.deployVerticle(new MainVerticle(), ar -> {
            if (ar.succeeded()) {
                System.out.println("MainVerticle deployed");
            } else {
                System.err.println("Failed to deploy MainVerticle: " + ar.cause().getMessage());
                ar.cause().printStackTrace();
                // A failed deployment must terminate the JVM so the container
                // runtime restarts it instead of reporting a healthy process.
                System.exit(1);
            }
        });
    }
}
