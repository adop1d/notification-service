package com.notifications.api;

import com.notifications.persistence.NotificationRepository;

import io.vertx.core.Future;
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

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * T026: Unit test for cancel endpoint — cancel a delivered notification returns 400
 * (FR-007: reject cancellation if status is not 'scheduled').
 */
@ExtendWith(VertxExtension.class)
class CancelNotificationTest {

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
    void cancelDeliveredNotificationReturns400(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();
        WebClient client = WebClient.create(vertx, new WebClientOptions().setDefaultPort(8080));

        UUID id = UUID.randomUUID();
        // repository.cancel returns false when notification is not in 'scheduled' state
        when(repository.cancel(any(UUID.class))).thenReturn(Future.succeededFuture(false));

        client.delete(8080, "localhost", "/api/v1/notifications/" + id)
            .send(ar -> {
                ctx.verify(() -> {
                    assertTrue(ar.succeeded());
                    assertEquals(400, ar.result().statusCode());
                    JsonObject body = ar.result().bodyAsJsonObject();
                    assertTrue(body.getString("error").contains("cancellable"));
                    verify(repository, times(1)).cancel(id);
                    checkpoint.flag();
                });
            });
    }

    @Test
    void cancelScheduledNotificationReturns204(VertxTestContext ctx) {
        Checkpoint checkpoint = ctx.checkpoint();
        WebClient client = WebClient.create(vertx, new WebClientOptions().setDefaultPort(8080));

        UUID id = UUID.randomUUID();
        when(repository.cancel(any(UUID.class))).thenReturn(Future.succeededFuture(true));

        client.delete(8080, "localhost", "/api/v1/notifications/" + id)
            .send(ar -> {
                ctx.verify(() -> {
                    assertTrue(ar.succeeded());
                    assertEquals(204, ar.result().statusCode());
                    checkpoint.flag();
                });
            });
    }
}
