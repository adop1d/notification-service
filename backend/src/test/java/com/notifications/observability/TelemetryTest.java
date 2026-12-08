package com.notifications.observability;

import com.notifications.config.AppConfig;
import com.notifications.testsupport.EnvFixtures;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the single telemetry SDK: local no-op mode, bounded asynchronous
 * export in the cloud, and the non-sensitive span contract.
 */
class TelemetryTest {

    @Test
    void localConfigurationDisablesExportWithoutBreakingSpans() {
        AppConfig config = AppConfig.fromEnvironment(Map.of("APP_ENV", "local"));
        Telemetry telemetry = Telemetry.initialize(config);

        try {
            assertFalse(telemetry.enabled());
            assertFalse(telemetry.batchExport());
            assertEquals(0, telemetry.maxQueueSize());
            assertNotNull(telemetry.tracer());
            Span span = telemetry.startHttpServerSpan("GET", "/health", "http", "localhost");
            span.end();
        } finally {
            telemetry.shutdown();
        }
    }

    @Test
    void cloudConfigurationUsesTheBoundedBatchExporter() {
        AppConfig config = AppConfig.fromEnvironment(EnvFixtures.production());
        Telemetry telemetry = Telemetry.initialize(config, new CapturingSpanExporter());

        try {
            assertTrue(telemetry.enabled());
            assertTrue(telemetry.batchExport());
            assertEquals(2048, telemetry.maxQueueSize());
        } finally {
            telemetry.shutdown();
        }
    }

    @Test
    void httpServerSpanUsesTheSemanticRouteFields() {
        CapturingSpanExporter exporter = new CapturingSpanExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);

        try {
            Span span = telemetry.startHttpServerSpan("GET", "/api/v1/notifications",
                "https", "api.notifications-prod.dev");
            span.setAttribute("http.response.status_code", 200L);
            span.end();
            telemetry.flush();

            SpanData data = exporter.single();
            assertEquals("http.server GET /api/v1/notifications", data.getName());
            assertEquals("GET", attribute(data, "http.request.method"));
            assertEquals("/api/v1/notifications", attribute(data, "http.route"));
            assertEquals("https", attribute(data, "url.scheme"));
            assertEquals("api.notifications-prod.dev", attribute(data, "server.address"));
            assertNull(attribute(data, "userId"));
            assertNull(attribute(data, "http.request.header.authorization"));
        } finally {
            telemetry.shutdown();
        }
    }

    @Test
    void websocketConnectionSpanNeverCarriesTheUserId() {
        CapturingSpanExporter exporter = new CapturingSpanExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);

        try {
            Span span = telemetry.startWebSocketConnectionSpan();
            span.setAttribute("websocket.outcome", "accepted");
            span.end();
            telemetry.flush();

            SpanData data = exporter.single();
            assertEquals("websocket.connection", data.getName());
            assertEquals("accepted", attribute(data, "websocket.outcome"));
            assertNull(attribute(data, "userId"));
            assertNull(attribute(data, "user.id"));
        } finally {
            telemetry.shutdown();
        }
    }

    @Test
    void websocketDeliverySpanIdentifiesOnlyTheNotification() {
        CapturingSpanExporter exporter = new CapturingSpanExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);
        UUID notificationId = UUID.randomUUID();

        try {
            Span span = telemetry.startWebSocketDeliverySpan(notificationId);
            span.setAttribute("websocket.outcome", "delivered");
            span.end();
            telemetry.flush();

            SpanData data = exporter.single();
            assertEquals("websocket.delivery", data.getName());
            assertEquals(notificationId.toString(), attribute(data, "notification.id"));
            assertEquals("delivered", attribute(data, "websocket.outcome"));
            assertNull(attribute(data, "userId"));
        } finally {
            telemetry.shutdown();
        }
    }

    @Test
    void pubSubSpansCarryNoMessagePayloadOrOwner() {
        CapturingSpanExporter exporter = new CapturingSpanExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);
        UUID notificationId = UUID.randomUUID();

        try {
            Span publish = telemetry.startPubSubPublishSpan("notification-delivery",
                notificationId, 2);
            publish.end();
            Span consume = telemetry.startPubSubConsumeSpan("notification-delivery",
                notificationId, 2);
            consume.end();
            telemetry.flush();

            assertEquals(2, exporter.spans().size());
            SpanData publishData = exporter.spans().get(0);
            assertEquals("pubsub.publish notification-delivery", publishData.getName());
            assertEquals("google_pubsub", attribute(publishData, "messaging.system"));
            assertEquals("notification-delivery",
                attribute(publishData, "messaging.destination.name"));
            assertEquals(notificationId.toString(), attribute(publishData, "notification.id"));
            assertEquals("2", String.valueOf(attribute(publishData, "delivery.attempt")));
            assertNull(attribute(publishData, "userId"));
            assertNull(attribute(publishData, "title"));
            assertNull(attribute(publishData, "body"));

            SpanData consumeData = exporter.spans().get(1);
            assertEquals("pubsub.consume notification-delivery", consumeData.getName());
            assertNull(attribute(consumeData, "userId"));
        } finally {
            telemetry.shutdown();
        }
    }

    @Test
    void databaseSpanUsesOperationAndTableOnly() {
        CapturingSpanExporter exporter = new CapturingSpanExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);

        try {
            Span span = telemetry.startDatabaseSpan("select", "notifications");
            span.end();
            telemetry.flush();

            SpanData data = exporter.single();
            assertEquals("db.select notifications", data.getName());
            assertNull(attribute(data, "db.statement"));
            assertNull(attribute(data, "userId"));
        } finally {
            telemetry.shutdown();
        }
    }

    private static String attribute(SpanData data, String key) {
        String stringValue = data.getAttributes()
            .get(io.opentelemetry.api.common.AttributeKey.stringKey(key));
        if (stringValue != null) {
            return stringValue;
        }
        Long longValue = data.getAttributes()
            .get(io.opentelemetry.api.common.AttributeKey.longKey(key));
        return longValue != null ? String.valueOf(longValue) : null;
    }

    private static final class CapturingSpanExporter implements SpanExporter {

        private final List<SpanData> spans = new CopyOnWriteArrayList<>();

        @Override
        public CompletableResultCode export(Collection<SpanData> batch) {
            spans.addAll(batch);
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode flush() {
            return CompletableResultCode.ofSuccess();
        }

        @Override
        public CompletableResultCode shutdown() {
            return CompletableResultCode.ofSuccess();
        }

        List<SpanData> spans() {
            return spans;
        }

        SpanData single() {
            assertEquals(1, spans.size(), "expected exactly one exported span");
            return spans.get(0);
        }
    }
}
