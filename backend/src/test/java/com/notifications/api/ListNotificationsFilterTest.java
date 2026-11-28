package com.notifications.api;

import com.notifications.persistence.NotificationRepository;

import io.vertx.core.Future;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.client.WebClient;
import io.vertx.ext.web.client.WebClientOptions;
import io.vertx.junit5.Checkpoint;
import io.vertx.junit5.VertxExtension;
import io.vertx.junit5.VertxTestContext;
import io.temporal.client.WorkflowClient;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * T022: Unit test for list endpoint with status and date filters.
 */
@ExtendWith(VertxExtension.class)
class ListNotificationsFilterTest {

    private NotificationRepository repository;
    private WorkflowClient workflowClient;
    private NotificationVerticle verticle;

    @BeforeEach
    void setUp(VertxTestContext ctx) {
        repository = Mockito.mock(NotificationRepository.class);
        workflowClient = Mockito.mock(WorkflowClient.class);
        verticle = new NotificationVerticle(repository, workflowClient);
        vertx.deployVerticle(verticle, ctx.succeeding(id -> ctx.flagComplete()));
    }

    @Test
    void statusFilterReturnsMatchingNotifications(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();
        WebClient client = WebClient.create(vertx, new WebClientOptions().setDefaultPort(8080));

        UUID id1 = UUID.randomUUID();
        NotificationRepository.NotificationRow row1 =
            new NotificationRepository.NotificationRow(
                id1, "user-1", "T1", "B1",
                Instant.parse("2026-11-28T10:00:00Z"), "scheduled", "websocket",
                0, 5, Instant.now(), null, null, "wf-1");
        when(repository.findByUserIdAndStatus("user-1", "scheduled"))
            .thenReturn(Future.succeededFuture(List.of(row1)));

        client.get(8080, "localhost", "/api/v1/notifications")
            .addQueryParam("userId", "user-1")
            .addQueryParam("status", "scheduled")
            .send(ar -> {
                ctx.verify(() -> {
                    assertTrue(ar.succeeded());
                    assertEquals(200, ar.result().statusCode());
                    JsonArray body = ar.result().bodyAsJsonArray();
                    assertEquals(1, body.size());
                    assertEquals("scheduled", body.getJsonObject(0).getString("status"));
                    verify(repository, times(1)).findByUserIdAndStatus("user-1", "scheduled");
                    checkpoint.flag();
                });
            });
    }

    @Test
    void dateRangeFilterUsesDateRangeQuery(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();
        WebClient client = WebClient.create(vertx, new WebClientOptions().setDefaultPort(8080));

        when(repository.findByUserIdAndDateRange(anyString(), any(), any()))
            .thenReturn(Future.succeededFuture(List.of()));

        client.get(8080, "localhost", "/api/v1/notifications")
            .addQueryParam("userId", "user-1")
            .addQueryParam("from", "2026-11-28T09:00:00Z")
            .addQueryParam("to", "2026-11-28T11:00:00Z")
            .send(ar -> {
                ctx.verify(() -> {
                    assertTrue(ar.succeeded());
                    assertEquals(200, ar.result().statusCode());
                    verify(repository, times(1)).findByUserIdAndDateRange(
                        "user-1",
                        Instant.parse("2026-11-28T09:00:00Z"),
                        Instant.parse("2026-11-28T11:00:00Z"));
                    checkpoint.flag();
                });
            });
    }
}
