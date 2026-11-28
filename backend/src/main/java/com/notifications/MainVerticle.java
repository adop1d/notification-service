package com.notifications;

import com.notifications.api.NotificationVerticle;
import com.notifications.temporal.NotificationDeliveryWorkflowImpl;
import com.notifications.temporal.activities.*;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;

import io.temporal.client.WorkflowClient;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;

/**
 * Vert.x entry point. Registers the Temporal worker (best-effort) and deploys the
 * NotificationVerticle which owns the HTTP server (REST + WebSocket).
 * If Temporal is unavailable, the REST API still starts; scheduling will fail
 * gracefully until Temporal is reachable.
 */
public class MainVerticle extends AbstractVerticle {

    @Override
    public void start(Promise<Void> startPromise) {
        // Temporal client + worker (best-effort; do not block API startup)
        WorkflowClient workflowClient = null;
        try {
            String temporalAddress = System.getenv("TEMPORAL_ADDRESS");
            if (temporalAddress == null || temporalAddress.isBlank()) {
                temporalAddress = "localhost:7233";
            }

            WorkflowServiceStubsOptions.Builder stubsOpts =
                WorkflowServiceStubsOptions.newBuilder().setTarget(temporalAddress);
            WorkflowServiceStubs serviceStubs = WorkflowServiceStubs.newServiceStubs(stubsOpts.build());
            workflowClient = WorkflowClient.newInstance(serviceStubs);
            WorkerFactory workerFactory = WorkerFactory.newInstance(workflowClient);

            Worker workflowWorker = workerFactory.newWorker("notification-delivery-task-queue");
            workflowWorker.registerWorkflowImplementationTypes(NotificationDeliveryWorkflowImpl.class);
            workflowWorker.registerActivitiesImplementations(
                new WaitUntilScheduledActivity(),
                new CheckConnectionActivity(),
                new PushWebSocketActivity(),
                new PersistDeliveryActivity(),
                new RetryWithBackoffActivity()
            );
            workerFactory.start();

            System.out.println("Temporal worker connected to " + temporalAddress);
        } catch (Exception e) {
            System.err.println("Temporal unavailable, continuing without it: " + e.getMessage());
            workflowClient = null;
        }

        // Deploy the API verticle (owns the HTTP server) regardless of Temporal
        String postgresUrl = System.getenv("POSTGRES_URL");
        String postgresUser = System.getenv("POSTGRES_USER");
        String postgresPassword = System.getenv("POSTGRES_PASSWORD");
        if (postgresUrl == null) postgresUrl = "jdbc:postgresql://localhost:5432/notifications";
        if (postgresUser == null) postgresUser = "notifications";
        if (postgresPassword == null) postgresPassword = "notifications";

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
