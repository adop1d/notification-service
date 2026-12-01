package com.notifications.api;

import com.notifications.concurrency.NotificationLockRegistry;
import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.persistence.NotificationRepository;
import com.notifications.websocket.WebSocketSessionManager;
import com.notifications.temporal.NotificationDeliveryWorkflow;
import com.notifications.temporal.NotificationDeliveryInput;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.http.ServerWebSocket;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.ResponseContentTypeHandler;

import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.WorkflowStub;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * REST API + WebSocket server verticle.
 *
 * Endpoints:
 *   POST   /api/v1/notifications      schedule a notification
 *   GET    /api/v1/notifications      list notifications by user
 *   GET    /api/v1/notifications/{id} get notification detail
 *   GET    /api/v1/notifications/stats stats summary
 *   GET    /health                    liveness
 *   WS     /ws/notifications?userId=  real-time push
 */
public class NotificationVerticle extends AbstractVerticle {

    private static final int DEFAULT_MAX_ATTEMPTS = 5;

    private final NotificationRepository repository;
    private final WorkflowClient workflowClient;
    private final WebSocketSessionManager sessionManager;
    private final NotificationLockRegistry lockRegistry;
    private final ObjectMapper mapper = new ObjectMapper();
    private final StructuredLogger log = new StructuredLogger("notification-api");

    public NotificationVerticle(String postgresUrl, String postgresUser,
                                String postgresPassword, WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient) {
        this(new NotificationRepository(postgresUrl, postgresUser, postgresPassword),
            sessionManager, workflowClient, new NotificationLockRegistry());
    }

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient) {
        this(repository, sessionManager, workflowClient, new NotificationLockRegistry());
    }

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient,
                                NotificationLockRegistry lockRegistry) {
        this.repository = repository;
        this.sessionManager = sessionManager;
        this.workflowClient = workflowClient;
        this.lockRegistry = lockRegistry;
    }

    @Override
    public void start(Promise<Void> startPromise) {
        Router router = Router.router(vertx);
        router.route().handler(BodyHandler.create());
        router.route().handler(ResponseContentTypeHandler.create());

        router.get("/health").handler(this::health);
        router.get("/api/v1/health").handler(this::health);
        router.get("/metrics").handler(this::metrics);

        // REST routes
        router.post("/api/v1/notifications").handler(this::scheduleNotification);
        router.get("/api/v1/notifications").handler(this::listNotifications);
        // Register stats before :id so "stats" is not parsed as a UUID.
        router.get("/api/v1/notifications/stats").handler(this::stats);
        router.get("/api/v1/notifications/:id").handler(this::getNotification);
        router.delete("/api/v1/notifications/:id").handler(this::cancelNotification);

        // WebSocket route
        router.get("/ws/notifications").handler(this::websocketHandler);

        vertx.createHttpServer()
            .requestHandler(router)
            .listen(8080, ar -> {
                if (ar.succeeded()) {
                    startPromise.complete();
                    System.out.println("NotificationVerticle HTTP server on port 8080");
                } else {
                    startPromise.fail(ar.cause());
                }
            });
    }

    /* ---------- POST schedule ---------- */
    private void scheduleNotification(RoutingContext rc) {
        try {
            ScheduleRequest req = mapper.readValue(
                rc.getBodyAsString(), ScheduleRequest.class);

            if (req.userId() == null || req.userId().isBlank()) {
                sendError(rc, 400, "userId is required");
                return;
            }
            if (req.title() == null || req.title().isBlank() || req.title().length() > 200) {
                sendError(rc, 400, "title must be 1-200 characters");
                return;
            }
            if (req.body() == null || req.body().isBlank()) {
                sendError(rc, 400, "body is required");
                return;
            }
            Instant scheduledAt;
            try {
                scheduledAt = OffsetDateTime.parse(req.scheduledAt()).toInstant();
            } catch (Exception e) {
                sendError(rc, 400, "scheduledAt must be a valid date-time");
                return;
            }
            if (!scheduledAt.isAfter(Instant.now())) {
                sendError(rc, 400, "scheduled_at must be in the future");
                return;
            }
            String channel = req.channel() != null ? req.channel() : "websocket";
            if (!"websocket".equals(channel)) {
                sendError(rc, 400, "channel must be 'websocket'");
                return;
            }

            String idempotencyKey = rc.request().getHeader("Idempotency-Key");
            if (idempotencyKey != null
                && (idempotencyKey.isBlank() || idempotencyKey.length() > 255)) {
                sendError(rc, 400, "Idempotency-Key must be 1-255 characters");
                return;
            }

            if (idempotencyKey == null) {
                insertAndStart(rc, req, scheduledAt, channel, null);
                return;
            }

            repository.findByUserIdAndIdempotencyKey(req.userId(), idempotencyKey)
                .onComplete(ar -> {
                    if (ar.failed()) {
                        sendError(rc, 500, "Query failed: " + ar.cause().getMessage());
                    } else if (ar.result().isPresent()) {
                        sendJson(rc, 200, toResponse(ar.result().get()));
                    } else {
                        insertAndStart(rc, req, scheduledAt, channel, idempotencyKey);
                    }
                });
        } catch (Exception e) {
            sendError(rc, 400, "Invalid request body: " + e.getMessage());
        }
    }

    private void insertAndStart(RoutingContext rc, ScheduleRequest req, Instant scheduledAt,
                                String channel, String idempotencyKey) {
        UUID id = UUID.randomUUID();
        String temporalWorkflowId = "notification-" + id;

        repository.insert(id, req.userId(), req.title(), req.body(),
            scheduledAt, channel, temporalWorkflowId, idempotencyKey)
            .onComplete(ar -> {
                if (ar.failed()) {
                    sendError(rc, 500, "Failed to persist notification: " + ar.cause().getMessage());
                    return;
                }
                if (!ar.result()) {
                    // Unique partial index lost the race: return the existing row.
                    if (idempotencyKey != null) {
                        repository.findByUserIdAndIdempotencyKey(req.userId(), idempotencyKey)
                            .onComplete(existing -> {
                                if (existing.succeeded() && existing.result().isPresent()) {
                                    sendJson(rc, 200, toResponse(existing.result().get()));
                                } else {
                                    sendError(rc, 500, "Failed to resolve idempotent notification");
                                }
                            });
                    } else {
                        sendError(rc, 500, "Duplicate notification");
                    }
                    return;
                }
                startWorkflow(rc, id, temporalWorkflowId, req, scheduledAt, channel);
            });
    }

    private void startWorkflow(RoutingContext rc, UUID id, String temporalWorkflowId,
                               ScheduleRequest req, Instant scheduledAt, String channel) {
        WorkflowOptions options = WorkflowOptions.newBuilder()
            .setWorkflowId(temporalWorkflowId)
            .setTaskQueue("notification-delivery-task-queue")
            .build();
        NotificationDeliveryWorkflow workflow = workflowClient.newWorkflowStub(
            NotificationDeliveryWorkflow.class, options);
        NotificationDeliveryInput input = new NotificationDeliveryInput(
            id.toString(), req.userId(), scheduledAt, req.title(), req.body(),
            DEFAULT_MAX_ATTEMPTS);

        // WorkflowStub.start() returns immediately; run it off the event loop so
        // the gRPC call cannot block the HTTP server.
        vertx.executeBlocking(() -> {
            WorkflowStub.fromTyped(workflow).start(input);
            return null;
        }).onComplete(ar -> {
            if (ar.succeeded()) {
                NotificationRepository.NotificationRow row =
                    new NotificationRepository.NotificationRow(
                        id, req.userId(), req.title(), req.body(), scheduledAt,
                        "scheduled", channel, 0, DEFAULT_MAX_ATTEMPTS,
                        Instant.now(), null, null, temporalWorkflowId);
                log.info("scheduled", "notificationId", id, "userId", req.userId(),
                    "scheduledAt", scheduledAt);
                MetricsRegistry.instance().incrementNotifications("scheduled");
                sendJson(rc, 201, toResponse(row));
            } else {
                log.error("schedule_failed", ar.cause(), "notificationId", id,
                    "userId", req.userId());
                // Roll back the orphaned schedule so no non-durable row remains.
                repository.delete(id).onComplete(delAr -> {
                    if (delAr.failed()) {
                        System.err.println("Failed to roll back orphaned notification " + id
                            + ": " + delAr.cause());
                    }
                    sendError(rc, 503, "Temporal unavailable; no durable schedule was created: "
                        + ar.cause().getMessage());
                });
            }
        });
    }

    /* ---------- GET list ---------- */
    private void listNotifications(RoutingContext rc) {
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            sendError(rc, 400, "userId is required");
            return;
        }
        String status = rc.request().getParam("status");
        String from = rc.request().getParam("from");
        String to = rc.request().getParam("to");

        if (from != null && to != null) {
            try {
                Instant fromInstant = OffsetDateTime.parse(from).toInstant();
                Instant toInstant = OffsetDateTime.parse(to).toInstant();
                repository.findByUserIdAndDateRange(userId, fromInstant, toInstant)
                    .onComplete(ar -> {
                        if (ar.succeeded()) {
                            sendJsonArray(rc, 200, ar.result());
                        } else {
                            sendError(rc, 500, "Query failed: " + ar.cause().getMessage());
                        }
                    });
            } catch (Exception e) {
                sendError(rc, 400, "Invalid from/to date-time");
            }
        } else {
            repository.findByUserIdAndStatus(userId, status)
                .onComplete(ar -> {
                    if (ar.succeeded()) {
                        sendJsonArray(rc, 200, ar.result());
                    } else {
                        sendError(rc, 500, "Query failed: " + ar.cause().getMessage());
                    }
                });
        }
    }

    /* ---------- GET detail ---------- */
    private void getNotification(RoutingContext rc) {
        UUID id = parseId(rc);
        if (id == null) {
            return;
        }
        repository.findById(id)
            .onComplete(ar -> {
                if (ar.succeeded() && ar.result().isPresent()) {
                    sendJson(rc, 200, toResponse(ar.result().get()));
                } else if (ar.succeeded()) {
                    sendError(rc, 404, "Notification not found");
                } else {
                    sendError(rc, 500, "Query failed: " + ar.cause().getMessage());
                }
            });
    }

    /* ---------- DELETE cancel ---------- */
    private void cancelNotification(RoutingContext rc) {
        UUID id = parseId(rc);
        if (id == null) {
            return;
        }

        repository.findById(id).onComplete(ar -> {
            if (ar.failed()) {
                sendError(rc, 500, "Query failed: " + ar.cause().getMessage());
                return;
            }
            if (ar.result().isEmpty()) {
                sendError(rc, 404, "Notification not found");
                return;
            }
            NotificationRepository.NotificationRow row = ar.result().get();
            if (!"scheduled".equals(row.status()) && !"sending".equals(row.status())) {
                sendError(rc, 400, "Notification not in cancellable state");
                return;
            }

            // Serialize the cancel update + signal against the push activity so
            // either cancel wins (before write) or delivered wins (after write).
            vertx.executeBlocking(() -> {
                ReentrantLock lock = lockRegistry.lock(id);
                try {
                    boolean cancelled = repository.cancel(id)
                        .toCompletionStage().toCompletableFuture().join();
                    if (cancelled) {
                        String workflowId = row.temporalWorkflowId() != null
                            ? row.temporalWorkflowId() : "notification-" + id;
                        try {
                            WorkflowStub stub =
                                workflowClient.newUntypedWorkflowStub(workflowId);
                            stub.signal("cancel");
                        } catch (Exception e) {
                            // Workflow may already be complete; DB status is the source of truth.
                            log.warn("cancel_signal_failed", "notificationId", id,
                                "error", e.getMessage());
                        }
                    }
                    return cancelled;
                } finally {
                    lockRegistry.unlock(id);
                }
            }).onComplete(cancelAr -> {
                if (cancelAr.failed()) {
                    sendError(rc, 500, "Cancel failed: " + cancelAr.cause().getMessage());
                } else if (cancelAr.result()) {
                    log.info("cancelled", "notificationId", id, "userId", row.userId());
                    rc.response().setStatusCode(204).end();
                } else {
                    sendError(rc, 400, "Notification not in cancellable state");
                }
            });
        });
    }

    /* ---------- GET stats ---------- */
    private void stats(RoutingContext rc) {
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            sendError(rc, 400, "userId is required");
            return;
        }
        repository.findByUserIdAndStatus(userId, null)
            .onComplete(ar -> {
                if (ar.succeeded()) {
                    List<NotificationRepository.NotificationRow> rows = ar.result();
                    int total = rows.size();
                    int delivered = (int) rows.stream()
                        .filter(r -> "delivered".equals(r.status())).count();
                    int failed = (int) rows.stream()
                        .filter(r -> "failed".equals(r.status())).count();
                    ObjectNode resp = mapper.createObjectNode();
                    resp.put("total", total);
                    resp.put("delivered", delivered);
                    resp.put("failed", failed);
                    sendJson(rc, 200, resp);
                } else {
                    sendError(rc, 500, "Stats query failed: " + ar.cause().getMessage());
                }
            });
    }

    /* ---------- WebSocket endpoint ---------- */
    private void websocketHandler(RoutingContext rc) {
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            rc.response().setStatusCode(400).end();
            return;
        }
        rc.request().toWebSocket(ar -> {
            if (ar.succeeded()) {
                ServerWebSocket ws = ar.result();
                sessionManager.register(userId, ws);
                ws.handler(buffer -> {
                    // Client messages are ignored; the server only pushes.
                });
                signalReconnect(userId);
            } else {
                rc.response().setStatusCode(400).end();
            }
        });
    }

    /** Reconnect short-circuits the workflow backoff for pending notifications. */
    private void signalReconnect(String userId) {
        repository.findNonTerminalByUserId(userId).onComplete(ar -> {
            if (ar.failed()) {
                return;
            }
            for (NotificationRepository.NotificationRow row : ar.result()) {
                String workflowId = row.temporalWorkflowId();
                if (workflowId == null) {
                    continue;
                }
                vertx.executeBlocking(() -> {
                    try {
                        NotificationDeliveryWorkflow workflow =
                            workflowClient.newWorkflowStub(
                                NotificationDeliveryWorkflow.class,
                                WorkflowOptions.newBuilder()
                                    .setWorkflowId(workflowId)
                                    .setTaskQueue("notification-delivery-task-queue")
                                    .build());
                        workflow.reconnect();
                    } catch (Exception ignored) {
                        // Workflow may have completed between the query and the signal.
                    }
                    return null;
                });
            }
        });
    }

    private void health(RoutingContext rc) {
        ObjectNode resp = mapper.createObjectNode();
        resp.put("status", "UP");
        sendJson(rc, 200, resp);
    }

    private void metrics(RoutingContext rc) {
        rc.response()
            .putHeader("Content-Type", "text/plain; version=0.0.4; charset=utf-8")
            .end(MetricsRegistry.instance().render());
    }

    private UUID parseId(RoutingContext rc) {
        try {
            return UUID.fromString(rc.pathParam("id"));
        } catch (Exception e) {
            sendError(rc, 404, "Notification not found");
            return null;
        }
    }

    private void sendJson(RoutingContext rc, int status, ObjectNode body) {
        rc.response().setStatusCode(status)
            .putHeader("Content-Type", "application/json")
            .end(body.toString());
    }

    private void sendJsonArray(RoutingContext rc, int status,
                               List<NotificationRepository.NotificationRow> rows) {
        try {
            String json = mapper.writeValueAsString(
                rows.stream().map(this::toResponse).collect(Collectors.toList()));
            rc.response().setStatusCode(status)
                .putHeader("Content-Type", "application/json")
                .end(json);
        } catch (Exception e) {
            sendError(rc, 500, "Serialization failed");
        }
    }

    private ObjectNode toResponse(NotificationRepository.NotificationRow r) {
        ObjectNode n = mapper.createObjectNode();
        n.put("id", r.id().toString());
        n.put("userId", r.userId());
        n.put("title", r.title());
        n.put("body", r.body());
        n.put("scheduledAt", r.scheduledAt() != null ? r.scheduledAt().toString() : null);
        n.put("status", r.status());
        n.put("channel", r.channel());
        n.put("attempts", r.attempts());
        n.put("maxAttempts", r.maxAttempts());
        n.put("createdAt", r.createdAt() != null ? r.createdAt().toString() : null);
        n.put("deliveredAt", r.deliveredAt() != null ? r.deliveredAt().toString() : null);
        n.put("errorMessage", r.errorMessage());
        n.put("temporalWorkflowId", r.temporalWorkflowId());
        return n;
    }

    private void sendError(RoutingContext rc, int status, String message) {
        try {
            ObjectNode n = mapper.createObjectNode();
            n.put("error", message);
            rc.response().setStatusCode(status)
                .putHeader("Content-Type", "application/json")
                .end(n.toString());
        } catch (Exception ignored) {
            rc.response().setStatusCode(status).end(message);
        }
    }
}
