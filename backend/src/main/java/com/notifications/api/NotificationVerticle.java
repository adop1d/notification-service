package com.notifications.api;

import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.observability.Telemetry;
import com.notifications.auth.AuthException;
import com.notifications.auth.AuthHandler;
import com.notifications.auth.AuthContext;
import com.notifications.ratelimit.RateLimitDecision;
import com.notifications.ratelimit.TokenBucketRateLimiter;
import com.notifications.persistence.NotificationRepository;
import com.notifications.persistence.DeliveryDestinationRepository;
import com.notifications.websocket.WebSocketSessionManager;
import com.notifications.temporal.NotificationDeliveryWorkflow;
import com.notifications.temporal.NotificationDeliveryInput;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Promise;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.HttpServerOptions;
import io.vertx.core.http.ServerWebSocket;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.ResponseContentTypeHandler;

import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.client.WorkflowStub;

import io.opentelemetry.api.trace.Span;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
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

    private static final int DEFAULT_MAX_ATTEMPTS = 12;
    private static final int MAX_EXTERNAL_BODY = 4000;
    private static final java.util.Set<String> CHANNELS =
        java.util.Set.of("websocket", "email", "webpush");

    private final NotificationRepository repository;
    private final WorkflowClient workflowClient;
    private final WebSocketSessionManager sessionManager;
    private final int httpPort;
    private final int shutdownGraceSeconds;
    private final AuthHandler auth;
    private final CorsPolicy cors;
    private final TokenBucketRateLimiter rateLimiter;
    private final HttpServerOptions serverOptions;
    private final String activeProvider;
    private final DeliveryDestinationRepository destinations;
    private final int externalMaxAttempts;    private final ObjectMapper mapper = new ObjectMapper();
    private final StructuredLogger log = new StructuredLogger("notification-api");
    private HttpServer server;
    private Buffer openApiContract;

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient) {
        this(repository, sessionManager, workflowClient, 8080, 30);
    }

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient, int httpPort) {
        this(repository, sessionManager, workflowClient, httpPort, 30);
    }

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient,
                                int httpPort, int shutdownGraceSeconds) {
        this(repository, sessionManager, workflowClient, httpPort, shutdownGraceSeconds,
            null, null, null, null);
    }

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient,
                                int httpPort, int shutdownGraceSeconds,
                                AuthHandler auth,
                                CorsPolicy cors,
                                TokenBucketRateLimiter rateLimiter,
                                HttpServerOptions serverOptions) {
        this(repository, sessionManager, workflowClient, httpPort, shutdownGraceSeconds,
            auth, cors, rateLimiter, serverOptions, null, null, 5);
    }

    public NotificationVerticle(NotificationRepository repository,
                                WebSocketSessionManager sessionManager,
                                WorkflowClient workflowClient,
                                int httpPort, int shutdownGraceSeconds,
                                AuthHandler auth,
                                CorsPolicy cors,
                                TokenBucketRateLimiter rateLimiter,
                                HttpServerOptions serverOptions,
                                String activeProvider,
                                DeliveryDestinationRepository destinations,
                                int externalMaxAttempts) {
        this.repository = repository;
        this.sessionManager = sessionManager;
        this.workflowClient = workflowClient;
        this.httpPort = httpPort;
        this.shutdownGraceSeconds = shutdownGraceSeconds;
        this.auth = auth;
        this.cors = cors;
        this.rateLimiter = rateLimiter;
        this.serverOptions = serverOptions;
        this.activeProvider = activeProvider == null ? "none" : activeProvider;
        this.destinations = destinations;
        this.externalMaxAttempts = externalMaxAttempts;
    }

    @Override
    public void start(Promise<Void> startPromise) {
        Router router = Router.router(vertx);
        router.route().handler(BodyHandler.create());
        router.route().handler(ResponseContentTypeHandler.create());
        router.route().handler(this::traceRequest);
        router.route().handler(this::securityHeaders);

        if (auth != null) {
            router.route().failureHandler(AuthHandler::handleFailure);
        }
        if (cors != null) {
            router.route("/api/v1/*").handler(cors.rest());
        }

        router.get("/health").handler(this::health);
        router.get("/api/v1/health").handler(this::health);
        router.get("/metrics").handler(this::metrics);
        openApiContract = loadOpenApiContract();
        router.get("/api/v1/openapi.yaml").handler(this::openApi);
        router.get("/openapi.yaml").handler(this::openApi);

        // REST routes
        withRestGuards(router.post("/api/v1/notifications"), this::scheduleNotification);
        withRestGuards(router.get("/api/v1/notifications"), this::listNotifications);
        // Register stats before :id so "stats" is not parsed as a UUID.
        withRestGuards(router.get("/api/v1/notifications/stats"), this::stats);
        withRestGuards(router.get("/api/v1/notifications/:id"), this::getNotification);
        withRestGuards(router.delete("/api/v1/notifications/:id"), this::cancelNotification);

        // 006: destination consent routes.
        withRestGuards(router.get("/api/v1/delivery-destinations"), this::listDestinations);
        withRestGuards(router.put("/api/v1/delivery-destinations/email"), this::putEmailConsent);
        withRestGuards(router.delete("/api/v1/delivery-destinations/email"), this::deleteEmail);
        withRestGuards(router.put("/api/v1/delivery-destinations/webpush"),
            this::putWebPushToken);
        withRestGuards(router.delete("/api/v1/delivery-destinations/webpush"),
            this::deleteWebPush);

        // WebSocket route
        io.vertx.ext.web.Route websocket = router.get("/ws/notifications");
        if (cors != null) {
            websocket.handler(cors.websocket());
        }
        if (auth != null) {
            websocket.handler(auth.websocket()).handler(this::websocketRateLimit);
        }
        websocket.handler(this::websocketHandler);

        server = serverOptions == null ? vertx.createHttpServer()
            : vertx.createHttpServer(serverOptions);
        server.requestHandler(router)
            .listen(httpPort, ar -> {
                if (ar.succeeded()) {
                    startPromise.complete();
                    log.info("api_listening", "http.port", httpPort);
                } else {
                    startPromise.fail(ar.cause());
                }
            });
    }

    @Override
    public void stop(Promise<Void> stopPromise) {
        if (server == null) {
            stopPromise.complete();
            return;
        }
        long timer = vertx.setTimer(Math.max(1, shutdownGraceSeconds) * 1000L,
            ignored -> stopPromise.tryComplete());
        server.close().onComplete(ar -> {
            vertx.cancelTimer(timer);
            stopPromise.tryComplete();
        });
    }

    private void openApi(RoutingContext rc) {
        if (openApiContract == null) {
            rc.response().setStatusCode(404).end("OpenAPI contract not found");
            return;
        }
        rc.response()
            .putHeader("Content-Type", "application/yaml")
            .end(openApiContract);
    }

    private static Buffer loadOpenApiContract() {
        try (InputStream in = NotificationVerticle.class.getClassLoader()
            .getResourceAsStream("contracts/openapi.yaml")) {
            return in == null ? null : Buffer.buffer(in.readAllBytes());
        } catch (IOException e) {
            return null;
        }
    }

    private void securityHeaders(RoutingContext rc) {
        rc.response()
            .putHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains")
            .putHeader("X-Content-Type-Options", "nosniff")
            .putHeader("X-Frame-Options", "DENY");
        rc.next();
    }

    private void traceRequest(RoutingContext rc) {
        Telemetry telemetry = Telemetry.current();
        String method = rc.request().method().name();
        String route = rc.normalizedPath();
        long started = System.nanoTime();
        if (telemetry == null || !telemetry.enabled()) {
            rc.next();
            return;
        }
        Span span = telemetry.startHttpServerSpan(method, route,
            rc.request().isSSL() ? "https" : "http", rc.request().host());
        rc.response().endHandler(ignored -> {
            int status = rc.response().getStatusCode();
            span.setAttribute("http.response.status_code", (long) status);
            span.end();
            log.info("http_request", "http.method", method, "http.route", route,
                "http.status_code", status,
                "duration_ms", (System.nanoTime() - started) / 1_000_000);
        });
        rc.next();
    }

    /* ---------- auth and rate-limit guards ---------- */
    private void withRestGuards(io.vertx.ext.web.Route route,
                                Handler<RoutingContext> handler) {
        if (auth != null) {
            route.handler(auth.rest()).handler(this::restRateLimit);
        }
        route.handler(handler);
    }

    private void restRateLimit(RoutingContext rc) {
        if (rateLimiter == null) {
            rc.next();
            return;
        }
        RateLimitDecision decision = rateLimiter.allow(
            AuthHandler.context(rc).subject(), remoteIp(rc));
        if (decision.allowed()) {
            rc.next();
        } else {
            TokenBucketRateLimiter.enforce(rc, decision);
        }
    }

    private void websocketRateLimit(RoutingContext rc) {
        if (rateLimiter == null) {
            rc.next();
            return;
        }
        RateLimitDecision decision = rateLimiter.allowWebSocketHandshake(
            AuthHandler.context(rc).subject(), remoteIp(rc));
        if (decision.allowed()) {
            rc.next();
        } else {
            TokenBucketRateLimiter.enforce(rc, decision);
        }
    }

    private String remoteIp(RoutingContext rc) {
        return rc.request().remoteAddress() == null
            ? "unknown" : rc.request().remoteAddress().host();
    }

    private boolean allowSelf(RoutingContext rc, String userId) {
        if (auth == null) {
            return true;
        }
        try {
            AuthHandler.requireSelf(rc, userId);
            return true;
        } catch (AuthException e) {
            rc.fail(e);
            return false;
        }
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
            if (!allowSelf(rc, req.userId())) {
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
            if (!CHANNELS.contains(channel)) {
                sendError(rc, 400, "channel must be websocket, email, or webpush");
                return;
            }
            if (!"websocket".equals(channel)) {
                if ("none".equals(activeProvider)) {
                    sendError(rc, 400, "channel_not_active",
                        channel + " channel is not active in this deployment");
                    return;
                }
                if (req.body().length() > MAX_EXTERNAL_BODY) {
                    sendError(rc, 400, "payload_too_large",
                        "body exceeds the external channel limit");
                    return;
                }
            }

            String idempotencyKey = rc.request().getHeader("Idempotency-Key");
            if (idempotencyKey != null
                && (idempotencyKey.isBlank() || idempotencyKey.length() > 255)) {
                sendError(rc, 400, "Idempotency-Key must be 1-255 characters");
                return;
            }

            if (!"websocket".equals(channel)) {
                requireDestination(rc, req, scheduledAt, channel, idempotencyKey);
                return;
            }
            continueSchedule(rc, req, scheduledAt, channel, idempotencyKey);
        } catch (Exception e) {
            sendError(rc, 400, "Invalid request body: " + e.getMessage());
        }
    }

    private void continueSchedule(RoutingContext rc, ScheduleRequest req, Instant scheduledAt,
                                  String channel, String idempotencyKey) {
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
    }

    /** External channels require an active consented destination at schedule time. */
    private void requireDestination(RoutingContext rc, ScheduleRequest req, Instant scheduledAt,
                                    String channel, String idempotencyKey) {
        if (destinations == null) {
            sendError(rc, 409, "consent_required",
                "no destination registry is available");
            return;
        }
        destinations.findActive(req.userId(), channel).onComplete(ar -> {
            if (ar.failed()) {
                sendError(rc, 500, "Destination query failed");
            } else if (ar.result().isEmpty()) {
                sendError(rc, 409, "consent_required",
                    "opt in to " + channel + " delivery before scheduling");
            } else {
                continueSchedule(rc, req, scheduledAt, channel, idempotencyKey);
            }
        });
    }

    private void insertAndStart(RoutingContext rc, ScheduleRequest req, Instant scheduledAt,
                                String channel, String idempotencyKey) {
        UUID id = UUID.randomUUID();
        String temporalWorkflowId = "notification-" + id;
        int maxAttempts = "websocket".equals(channel)
            ? DEFAULT_MAX_ATTEMPTS : externalMaxAttempts;

        repository.insert(id, req.userId(), req.title(), req.body(),
            scheduledAt, channel, maxAttempts, temporalWorkflowId, idempotencyKey)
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
                startWorkflow(rc, id, temporalWorkflowId, req, scheduledAt, channel, maxAttempts);
            });
    }

    private void startWorkflow(RoutingContext rc, UUID id, String temporalWorkflowId,
                               ScheduleRequest req, Instant scheduledAt, String channel,
                               int maxAttempts) {
        if (workflowClient == null) {
            repository.delete(id).onComplete(ignored ->
                sendError(rc, 503,
                    "Temporal unavailable; no durable schedule was created"));
            return;
        }
        WorkflowOptions options = WorkflowOptions.newBuilder()
            .setWorkflowId(temporalWorkflowId)
            .setTaskQueue("notification-delivery-task-queue")
            .build();
        NotificationDeliveryWorkflow workflow = workflowClient.newWorkflowStub(
            NotificationDeliveryWorkflow.class, options);
        NotificationDeliveryInput input = new NotificationDeliveryInput(
            id.toString(), req.userId(), scheduledAt, req.title(), req.body(),
            channel, maxAttempts);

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
                        "scheduled", channel, 0, maxAttempts,
                        Instant.now(), null, null, temporalWorkflowId, null, null);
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

    /* ---------- delivery destinations (006) ---------- */
    private void listDestinations(RoutingContext rc) {
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            sendError(rc, 400, "userId is required");
            return;
        }
        if (!allowSelf(rc, userId)) {
            return;
        }
        if (destinations == null) {
            sendError(rc, 503, "destination registry is unavailable");
            return;
        }
        Future<java.util.Optional<DeliveryDestinationRepository.DestinationRow>> email =
            destinations.findActive(userId, "email");
        Future<java.util.Optional<DeliveryDestinationRepository.DestinationRow>> push =
            destinations.findActive(userId, "webpush");
        Future.all(email, push).onComplete(ar -> {
            if (ar.failed()) {
                sendError(rc, 500, "Destination query failed");
                return;
            }
            ObjectNode response = mapper.createObjectNode();
            var available = response.putArray("availableChannels");
            availableChannels(activeProvider).forEach(available::add);
            var list = response.putArray("destinations");
            if (email.result().isPresent()) {
                list.add(masked(email.result().get()));
            }
            if (push.result().isPresent()) {
                list.add(masked(push.result().get()));
            }
            sendJson(rc, 200, response);
        });
    }

    static java.util.List<String> availableChannels(String provider) {
        if ("resend".equals(provider)) {
            return java.util.List.of("email");
        }
        if ("fcm".equals(provider)) {
            return java.util.List.of("webpush");
        }
        return java.util.List.of();
    }

    private ObjectNode masked(DeliveryDestinationRepository.DestinationRow row) {
        ObjectNode node = mapper.createObjectNode();
        node.put("channel", row.channel());
        node.put("status", row.status());
        node.put("displayHint", row.displayHint());
        node.put("consentedAt", row.consentedAt() != null
            ? row.consentedAt().toString() : null);
        return node;
    }

    private void putEmailConsent(RoutingContext rc) {
        if (destinations == null || !"resend".equals(activeProvider)) {
            sendError(rc, 409, "channel_not_active",
                "email channel is not active in this deployment");
            return;
        }
        if (!consentGiven(rc)) {
            sendError(rc, 400, "consent must be true");
            return;
        }
        AuthContext context = auth == null ? null : AuthHandler.context(rc);
        if (context == null || context.email() == null || context.email().isBlank()
            || !Boolean.TRUE.equals(context.emailVerified())) {
            sendError(rc, 409, "destination_unverified",
                "the authenticated identity has no verified email");
            return;
        }
        destinations.upsertEmailConsent(context.subject(), context.email())
            .onComplete(ar -> {
                if (ar.failed()) {
                    sendError(rc, 500, "Failed to record email consent");
                } else {
                    sendJson(rc, 200, masked(ar.result()));
                }
            });
    }

    private void deleteEmail(RoutingContext rc) {
        revoke(rc, "email");
    }

    private void putWebPushToken(RoutingContext rc) {
        if (destinations == null || !"fcm".equals(activeProvider)) {
            sendError(rc, 409, "channel_not_active",
                "web push channel is not active in this deployment");
            return;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode body =
                mapper.readTree(rc.getBodyAsString());
            if (!body.path("consent").asBoolean(false)) {
                sendError(rc, 400, "consent must be true");
                return;
            }
            String token = body.path("token").asText("");
            if (token.isBlank() || token.length() > 4096) {
                sendError(rc, 400, "token must be 1-4096 characters");
                return;
            }
            AuthContext context = auth == null ? null : AuthHandler.context(rc);
            String userId = context != null ? context.subject() : body.path("userId").asText("");
            if (userId == null || userId.isBlank()) {
                sendError(rc, 401, "authenticated user is required");
                return;
            }
            destinations.upsertWebPushToken(userId, token).onComplete(ar -> {
                if (ar.failed()) {
                    sendError(rc, 500, "Failed to register web push token");
                } else {
                    sendJson(rc, 200, masked(ar.result()));
                }
            });
        } catch (Exception e) {
            sendError(rc, 400, "Invalid request body");
        }
    }

    private void deleteWebPush(RoutingContext rc) {
        revoke(rc, "webpush");
    }

    private void revoke(RoutingContext rc, String channel) {
        if (destinations == null) {
            sendError(rc, 503, "destination registry is unavailable");
            return;
        }
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            AuthContext context = auth == null ? null : AuthHandler.context(rc);
            userId = context == null ? null : context.subject();
        }
        if (userId == null || userId.isBlank()) {
            sendError(rc, 400, "userId is required");
            return;
        }
        if (!allowSelf(rc, userId)) {
            return;
        }
        String finalUserId = userId;
        destinations.revoke(userId, channel).onComplete(ar -> {
            if (ar.failed()) {
                sendError(rc, 500, "Failed to revoke destination");
            } else if (!ar.result()) {
                sendError(rc, 404, "No " + channel + " destination exists");
            } else {
                log.info("destination_revoked", "userId", finalUserId, "channel", channel);
                rc.response().setStatusCode(204).end();
            }
        });
    }

    private boolean consentGiven(RoutingContext rc) {
        try {
            return mapper.readTree(rc.getBodyAsString()).path("consent").asBoolean(false);
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------- GET list ---------- */
    private void listNotifications(RoutingContext rc) {
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            sendError(rc, 400, "userId is required");
            return;
        }
        if (!allowSelf(rc, userId)) {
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
        Future<java.util.Optional<NotificationRepository.NotificationRow>> lookup =
            auth == null ? repository.findById(id)
                : repository.findByIdAndUserId(id, AuthHandler.context(rc).subject());
        lookup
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

        Future<java.util.Optional<NotificationRepository.NotificationRow>> lookup =
            auth == null ? repository.findById(id)
                : repository.findByIdAndUserId(id, AuthHandler.context(rc).subject());

        lookup.onComplete(ar -> {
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

            repository.cancel(id).onComplete(cancelAr -> {
                if (cancelAr.failed()) {
                    sendError(rc, 500, "Cancel failed: " + cancelAr.cause().getMessage());
                    return;
                }
                if (!cancelAr.result()) {
                    sendError(rc, 400, "Notification not in cancellable state");
                    return;
                }
                String workflowId = row.temporalWorkflowId() != null
                    ? row.temporalWorkflowId() : "notification-" + id;
                if (workflowClient != null) {
                    try {
                        WorkflowStub stub = workflowClient.newUntypedWorkflowStub(workflowId);
                        stub.signal("cancel");
                    } catch (Exception e) {
                        // Workflow may already be complete; DB status is the source of truth.
                        log.warn("cancel_signal_failed", "notificationId", id,
                            "error", e.getMessage());
                    }
                }
                log.info("cancelled", "notificationId", id, "userId", row.userId());
                rc.response().setStatusCode(204).end();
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
        Telemetry telemetry = Telemetry.current();
        Span span = telemetry != null && telemetry.enabled()
            ? telemetry.startWebSocketConnectionSpan() : null;
        String userId = rc.request().getParam("userId");
        if (userId == null || userId.isBlank()) {
            if (span != null) {
                span.setAttribute("websocket.outcome", "unauthorized").end();
            }
            log.warn("websocket_rejected", "websocket.outcome", "unauthorized");
            rc.response().setStatusCode(400).end();
            return;
        }
        if (!allowSelf(rc, userId)) {
            if (span != null) {
                span.setAttribute("websocket.outcome", "unauthorized").end();
            }
            return;
        }
        rc.request().toWebSocket(ar -> {
            if (ar.succeeded()) {
                ServerWebSocket ws = ar.result();
                sessionManager.register(userId, ws);
                ws.handler(buffer -> {
                    // Client messages are ignored; the server only pushes.
                });
                if (span != null) {
                    span.setAttribute("websocket.outcome", "accepted").end();
                }
                log.info("websocket_connected", "websocket.outcome", "accepted");
                signalReconnect(userId);
            } else {
                if (span != null) {
                    span.setAttribute("websocket.outcome", "forbidden").end();
                }
                log.warn("websocket_rejected", "websocket.outcome", "forbidden");
                rc.response().setStatusCode(400).end();
            }
        });
    }

    /** Reconnect short-circuits the workflow backoff for pending notifications. */
    private void signalReconnect(String userId) {
        if (workflowClient == null) {
            return;
        }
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
        n.put("errorCode", r.errorCode());
        n.put("providerMessageId", r.providerMessageId());
        return n;
    }

    private void sendError(RoutingContext rc, int status, String message) {
        sendError(rc, status, null, message);
    }

    private void sendError(RoutingContext rc, int status, String errorCode, String message) {
        try {
            ObjectNode n = mapper.createObjectNode();
            n.put("error", message);
            if (errorCode != null) {
                n.put("errorCode", errorCode);
            }
            rc.response().setStatusCode(status)
                .putHeader("Content-Type", "application/json")
                .end(n.toString());
        } catch (Exception ignored) {
            rc.response().setStatusCode(status).end(message);
        }
    }
}
