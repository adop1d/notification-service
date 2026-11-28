package com.notifications;

import com.notifications.api.NotificationVerticle;
import com.notifications.persistence.NotificationRepository;
import com.notifications.temporal.NotificationDeliveryWorkflowImpl;
import com.notifications.temporal.activities.*;
import com.notifications.websocket.WebSocketSessionManager;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;

import io.temporal.client.WorkflowClient;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;

/**
 * Vert.x entry point. Deploys the NotificationVerticle (HTTP server) and starts
 * a Temporal worker so Temporal SDK calls never run on the Vert.x event loop.
 *
 * Fail-fast: if the Temporal server is unavailable at startup, the verticle
 * fails to start with a clear error — no silent best-effort mode. Durable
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
        WorkflowClient workflowClient;
        try {
            WorkflowServiceStubsOptions.Builder stubsOpts =
                WorkflowServiceStubsOptions.newBuilder()
                    .setTarget(temporalAddress);
            serviceStubs = WorkflowServiceStubs.newServiceStubs(stubsOpts.build());
            workflowClient = WorkflowClient.newInstance(serviceStubs);
        } catch (Exception e) {
            startPromise.fail("Temporal server unavailable at " + temporalAddress
                + " — durable orchestration requires Temporal. Start Temporal and retry: " + e.getMessage());
            return;
        }

        WorkerFactory workerFactory = WorkerFactory.newInstance(workflowClient);

        // Shared dependencies injected into activities so they can access
        // WebSocket sessions and PostgreSQL persistence.
        WebSocketSessionManager sessionManager = new WebSocketSessionManager();
        NotificationRepository repository = new NotificationRepository(
            postgresUrl, postgresUser, postgresPassword
        );

        // Dedicated worker so Temporal SDK blocking calls don't block the event loop.
        Worker workflowWorker = workerFactory.newWorker("notification-delivery-task-queue");

        workflowWorker.registerWorkflowImplementationTypes(NotificationDeliveryWorkflowImpl.class);
        workflowWorker.registerActivitiesImplementations(
            new WaitUntilScheduledActivity(),
            new CheckConnectionActivity(sessionManager),
            new PushWebSocketActivity((userId, message) -> {
                io.vertx.core.http.ServerWebSocket session = sessionManager.getSession(userId);
                if (session != null) {
                    session.writeTextMessage(message, ar -> {
                        if (ar.succeeded()) {
                            System.out.println("Pushed to user " + userId);
                        } else {
                            System.err.println("Push failed for user " + userId + ": "
                                + (ar.cause() != null ? ar.cause().getMessage() : "unknown"));
                        }
                    });
                }
            }),
            new PersistDeliveryActivity(repository),
            new RetryWithBackoffActivity()
        );
        workerFactory.start();

        System.out.println("Temporal worker connected to " + temporalAddress);

        // Deploy the API verticle (owns the HTTP server).
        NotificationVerticle apiVerticle = new NotificationVerticle(
            postgresUrl, postgresUser, postgresPassword, workflowClient
        );
        vertx.deployVerticle(apiVerticle, ar -> {
            if (ar.succeeded()) {
                startPromise.complete();
                System.out.println("NotificationVerticle HTTP server started");
            } else {
                startPromise.fail(ar.cause());
            }
        });
    }

    public static void main(String[] args) {
        Vertx vertx = Vertx.vertx();
        vertx.deployVerticle(new MainVerticle(), ar -> {
            if (ar.succeeded()) {
                System.out.println("MainVerticle deployed");
            } else {
                System.err.println("Failed to deploy MainVerticle: " + ar.cause().getMessage());
                ar.cause().printStackTrace();
            }
        });
    }
}
