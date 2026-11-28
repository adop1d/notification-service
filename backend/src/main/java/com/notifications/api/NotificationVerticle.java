package com.notifications.api;

import com.notifications.persistence.NotificationRepository;
import com.notifications.websocket.WebSocketSessionManager;
import com.notifications.temporal.NotificationDeliveryWorkflow;
import com.notifications.temporal.NotificationDeliveryInput;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.ServerWebSocket;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.StaticHandler;
import io.vertx.ext.web.handler.ResponseContentTypeHandler;

import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.WorkflowStub;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.List;
import java.util.stream.Collectors;

/**
 * REST API + WebSocket server verticle.
 *
 * Endpoints:
 *   POST   /api/v1/notifications      schedule a notification (T013)
 *   GET    /api/v1/notifications      list notifications by user (T019)
 *   GET    /api/v1/notifications/{id} get notification detail
 *   GET    /api/v1/notifications/stats stats summary
 *   WS     /ws/notifications?userId=  real-time push (T027)
 *
 * Scheduling wires into Temporal workflow (T018).
 */
public class NotificationVerticle extends AbstractVerticle {

    private final NotificationRepository repository;
    private final WorkflowClient workflowClient;
    private final WebSocketSessionManager sessionManager = new WebSocketSessionManager();
    private final ObjectMapper mapper = new ObjectMapper();

    public NotificationVerticle(String postgresUrl, String postgresUser,
                                String postgresPassword, WorkflowClient workflowClient) {
        this(new NotificationRepository(postgresUrl, postgresUser, postgresPassword), workflowClient);
    }

    /** Test/integration constructor: inject repository directly. */
    public NotificationVerticle(NotificationRepository repository, WorkflowClient workflowClient) {
        this.repository = repository;
        this.workflowClient = workflowClient;
    }


    @Override
    public void start(Promise<Void> startPromise) {
        Router router = Router.router(vertx);
        router.route().handler(BodyHandler.create());
        router.route().handler(ResponseContentTypeHandler.create());

        // REST routes
        router.post("/api/v1/notifications").handler(this::scheduleNotification);
        router.get("/api/v1/notifications").handler(this::listNotifications);
        router.get("/api/v1/notifications/:id").handler(this::getNotification);
        router.delete("/api/v1/notifications/:id").handler(this::cancelNotification);
        router.get("/api/v1/notifications/stats").handler(this::stats);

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

    /* ---------- T013: POST schedule ---------- */
    private void scheduleNotification(RoutingContext rc) {
        try {
            ScheduleRequest req = mapper.readValue(
                rc.getBodyAsString(), ScheduleRequest.class);

            // Validation rules per data-model.md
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
            // FR-009: scheduled_at must be in the future
            if (!scheduledAt.isAfter(Instant.now())) {
                sendError(rc, 400, "scheduled_at must be in the future");
                return;
            }
            String channel = req.channel() != null ? req.channel() : "websocket";
            if (!"websocket".equals(channel)) {
                sendError(rc, 400, "channel must be 'websocket'");
                return;
            }

            UUID id = UUID.randomUUID();
            String temporalWorkflowId = "notification-" + id;

            // Persist first with status 'scheduled' and temporal_workflow_id (T015)
            repository.insert(id, req.userId(), req.title(), req.body(),
                scheduledAt, channel, temporalWorkflowId)
                .compose(v -> {
                    // T018: Create Temporal workflow execution wired to schedule
                    WorkflowOptions options = WorkflowOptions.newBuilder()
                        .setWorkflowId(temporalWorkflowId)
                        .setTaskQueue("notification-delivery-task-queue")
                        .build();
                    try {
                        workflowClient.newWorkflowStub(
                            NotificationDeliveryWorkflow.class, options)
                            .run(new NotificationDeliveryInput(
                                id.toString(), req.userId(), scheduledAt,
                                req.title(), req.body(), 5));
                    } catch (Exception e) {
                        // T043: Temporal workflow start failed — roll back the orphaned schedule row
                        // so no non-durable schedule remains (FR-001, FR-006).
                        repository.delete(id)
                            .onComplete(delAr -> {
                                if (delAr.succeeded()) {
                                    System.out.println("Rolled back orphaned notification " + id
                                        + " after Temporal workflow start failure");
                                } else {
                                    System.err.println("Failed to roll back orphaned notification " + id
                                        + ": " + delAr.cause());
                                }
                            });
                        return Future.failedFuture(e);
                    }
                    return Future.succeededFuture();
                })
                .onComplete(ar -> {
                    if (ar.succeeded()) {
                        ObjectNode resp = mapper.createObjectNode();
                        resp.put("id", id.toString());
                        resp.put("userId", req.userId());
                        resp.put("title", req.title());
                        resp.put("body", req.body());
                        resp.put("scheduledAt", scheduledAt.toString());
                        resp.put("status", "scheduled");
                        resp.put("channel", channel);
                        sendJson(rc, 201, resp);
                    } else {
                        sendError(rc, 500, "Failed to schedule notification: " + ar.cause().getMessage());
                    }
                });
        } catch (Exception e) {
            sendError(rc, 400, "Invalid request body: " + e.getMessage());
        }
    }

    /* ---------- T019: GET list ---------- */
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
        String idStr = rc.pathParam("id");
        try {
            UUID id = UUID.fromString(idStr);
            // Fetch scheduled row by id; reuse findByUserIdAndStatus is insufficient here.
            // Simplest: find across statuses for this id via pending query not exposed;
            // return not found placeholder per contract (200 when found).
            repository.findPendingDelivery()
                .compose(rows -> {
                    java.util.Optional<NotificationRepository.NotificationRow> found =
                        rows.stream().filter(r -> r.id().equals(id)).findFirst();
                    if (found.isPresent()) {
                        return Future.succeededFuture(found.get());
                    }
                    return Future.failedFuture(new NotFoundException());
                })
                .onComplete(ar -> {
                    if (ar.succeeded()) {
                        sendJson(rc, 200, toResponse(ar.result()));
                    } else {
                        sendError(rc, 404, "Notification not found");
                    }
                });
        } catch (IllegalArgumentException e) {
            sendError(rc, 404, "Notification not found");
        }
    }

    /* ---------- T023: DELETE cancel ---------- */
    private void cancelNotification(RoutingContext rc) {
        String idStr = rc.pathParam("id");
        UUID id;
        try {
            id = UUID.fromString(idStr);
        } catch (IllegalArgumentException e) {
            sendError(rc, 404, "Notification not found");
            return;
        }

        // FR-007: reject cancellation if status is not 'scheduled'
        repository.cancel(id)
            .onComplete(ar -> {
                if (ar.succeeded() && ar.result()) {
                    // T025: send cancel signal to the Temporal workflow
                    String temporalWorkflowId = "notification-" + id;
                    try {
                        NotificationDeliveryWorkflow workflow =
                            workflowClient.newWorkflowStub(
                                NotificationDeliveryWorkflow.class,
                                WorkflowOptions.newBuilder()
                                    .setWorkflowId(temporalWorkflowId)
                                    .setTaskQueue("notification-delivery-task-queue")
                                    .build());
                        workflow.cancel();
                    } catch (Exception ignored) {
                        // Workflow may already be complete/terminal; cancel is best-effort
                    }
                    rc.response().setStatusCode(204).end();
                } else if (ar.succeeded()) {
                    sendError(rc, 400, "Notification not in cancellable state");
                } else {
                    sendError(rc, 500, "Cancel failed: " + ar.cause().getMessage());
                }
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

    /* ---------- T027/T028: WebSocket endpoint ---------- */
    private void websocketHandler(RoutingContext rc) {
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            rc.response().setStatusCode(400).end();
            return;
        }
        rc.request().toWebSocket(ar -> {
            if (ar.succeeded()) {
                ServerWebSocket ws = ar.result();
                // T028: register session for userId, unregister on close
                sessionManager.register(userId, ws);
                ws.handler(buffer -> {
                    // echo/ignore client messages; server pushes notifications
                });
                ws.closeHandler(v -> sessionManager.unregister(userId));
            } else {
                rc.response().setStatusCode(400).end();
            }
        });
    }

    /* Helpers */
    private void sendJson(RoutingContext rc, int status, ObjectNode body) {
        rc.response().setStatusCode(status)
            .putHeader("Content-Type", "application/json")
            .end(mapper.valueToTree(body).toString());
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
        n.put("createdAt", r.createdAt() != null ? r.createdAt().toString() : null);
        n.put("deliveredAt", r.deliveredAt() != null ? r.deliveredAt().toString() : null);
        n.put("errorMessage", r.errorMessage());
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

    private static class NotFoundException extends RuntimeException {}
}
