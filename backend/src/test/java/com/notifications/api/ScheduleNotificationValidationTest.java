package com.notifications.api;

import com.notifications.persistence.NotificationRepository;
import com.notifications.temporal.NotificationDeliveryWorkflow;
import com.notifications.temporal.NotificationDeliveryInput;

import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.client.WebClient;
import io.vertx.ext.web.client.WebClientOptions;
import io.vertx.ext.web.codec.BodyCodec;
import io.vertx.junit5.Checkpoint;
import io.vertx.junit5.VertxExtension;
import io.vertx.junit5.VertxTestContext;
import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * T014: Unit test for schedule endpoint validation — past scheduled_at returns 400.
 * Uses Mockito to mock NotificationRepository and WorkflowClient so the test is
 * isolated from PostgreSQL and Temporal.
 */
@ExtendWith(VertxExtension.class)
class ScheduleNotificationValidationTest {

    private NotificationRepository repository;
    private WorkflowClient workflowClient;
    private NotificationVerticle verticle;

    @BeforeEach
    void setUp(VertxTestContext ctx) {
        repository = Mockito.mock(NotificationRepository.class);
        when(repository.insert(any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(io.vertx.core.Future.succeededFuture());

        workflowClient = Mockito.mock(WorkflowClient.class);

        verticle = new NotificationVerticle(repository, workflowClient);

        vertx.deployVerticle(verticle, ctx.succeeding(id -> ctx.flagComplete()));
    }

    @Test
    void pastScheduledAtReturns400(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();
        WebClient client = WebClient.create(vertx, new WebClientOptions().setDefaultPort(8080));

        String past = OffsetDateTime.now().minusMinutes(10).toString();
        JsonObject body = new JsonObject()
            .put("userId", "user-1")
            .put("title", "Past")
            .put("body", "should be rejected")
            .put("scheduledAt", past)
            .put("channel", "websocket");

        client.post(8080, "localhost", "/api/v1/notifications")
            .sendJsonObject(body, ar -> {
                ctx.verify(() -> {
                    assertTrue(ar.succeeded());
                    assertEquals(400, ar.result().statusCode());
                    checkpoint.flag();
                });
            });
    }

    @Test
    void futureScheduledAtReturns201(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();
        WebClient client = WebClient.create(vertx, new WebClientOptions().setDefaultPort(8080));

        String future = OffsetDateTime.now().plusMinutes(5).toString();
        JsonObject body = new JsonObject()
            .put("userId", "user-1")
            .put("title", "Future")
            .put("body", "valid")
            .put("scheduledAt", future)
            .put("channel", "websocket");

        client.post(8080, "localhost", "/api/v1/notifications")
            .sendJsonObject(body, ar -> {
                ctx.verify(() -> {
                    assertTrue(ar.succeeded());
                    assertEquals(201, ar.result().statusCode());
                    JsonObject resp = ar.result().bodyAsJsonObject();
                    assertEquals("scheduled", resp.getString("status"));
                    assertNotNull(resp.getString("id"));
                    checkpoint.flag();
                });
            });
    }

    // Hook for test injection
    NotificationRepository newRepository() {
        return repository;
    }
}
