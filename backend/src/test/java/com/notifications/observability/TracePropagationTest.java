package com.notifications.observability;

import com.notifications.delivery.DeliveryEvent;
import com.notifications.delivery.PubSubDeliveryBus;
import com.notifications.testsupport.EnvFixtures;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import io.vertx.core.Future;

import static org.junit.jupiter.api.Assertions.*;

class TracePropagationTest {

    @Test
    void injectsAndExtractsW3cContextForTemporalHeaders() {
        CapturingExporter exporter = new CapturingExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);
        Span parent = telemetry.tracer().spanBuilder("parent").startSpan();
        Map<String, String> carrier = new HashMap<>();

        try (Scope ignored = parent.makeCurrent()) {
            telemetry.injectTraceContext(carrier);
        }
        parent.end();

        String traceparent = carrier.get("traceparent");
        assertNotNull(traceparent);
        assertTrue(Pattern.matches("00-[0-9a-f]{32}-[0-9a-f]{16}-01", traceparent));
        assertTrue(traceparent.contains(parent.getSpanContext().getTraceId()));

        Context extracted = telemetry.extractTraceContext(carrier);
        Span child = telemetry.tracer().spanBuilder("child").setParent(extracted).startSpan();
        assertEquals(parent.getSpanContext().getTraceId(), child.getSpanContext().getTraceId());
        child.end();
        telemetry.shutdown();
    }

    @Test
    void pubSubPublishCarriesTraceparentWithoutUserData() {
        CapturingExporter exporter = new CapturingExporter();
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), exporter);
        FakeGateway gateway = new FakeGateway();
        PubSubDeliveryBus bus = new PubSubDeliveryBus(new PubSubDeliveryBus.Options(
            "notifications-prod", "notification-delivery", "ws-delivery", "pod-a",
            30, 600, 86400, true), gateway);
        bus.start().toCompletionStage().toCompletableFuture().join();

        Span parent = telemetry.tracer().spanBuilder("publish").startSpan();
        try (Scope ignored = parent.makeCurrent()) {
            bus.publish(new DeliveryEvent(UUID.randomUUID(), 1))
                .toCompletionStage().toCompletableFuture().join();
        }
        parent.end();

        assertNotNull(gateway.attributes);
        assertTrue(gateway.attributes.get("traceparent").contains(
            parent.getSpanContext().getTraceId()));
        assertFalse(gateway.attributes.containsKey("userId"));
        bus.close();
        telemetry.shutdown();
    }

    @Test
    void collectorFailureDropsSpansWithoutThrowing() {
        SpanExporter failing = new SpanExporter() {
            @Override
            public CompletableResultCode export(Collection<SpanData> spans) {
                return CompletableResultCode.ofFailure();
            }

            @Override
            public CompletableResultCode flush() {
                return CompletableResultCode.ofSuccess();
            }

            @Override
            public CompletableResultCode shutdown() {
                return CompletableResultCode.ofSuccess();
            }
        };
        Telemetry telemetry = Telemetry.initialize(EnvFixtures.production(), failing);

        assertDoesNotThrow(() -> {
            for (int i = 0; i < 2100; i++) {
                telemetry.tracer().spanBuilder("span-" + i).startSpan().end();
            }
            telemetry.flush();
        });
        telemetry.shutdown();
    }

    private static final class CapturingExporter implements SpanExporter {
        final List<SpanData> spans = new ArrayList<>();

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
    }

    private static final class FakeGateway implements PubSubDeliveryBus.Gateway {
        Map<String, String> attributes;

        @Override
        public Future<Void> ensureSubscription(String subscription, String topic,
                                               int ackDeadline, int retention, int ttl) {
            return Future.succeededFuture();
        }

        @Override
        public Future<Void> deleteSubscription(String subscription) {
            return Future.succeededFuture();
        }

        @Override
        public Future<String> publish(String topic, String payload,
                                      Map<String, String> attributes) {
            this.attributes = attributes;
            return Future.succeededFuture("1");
        }

        @Override
        public Future<Void> subscribe(java.util.function.Function<DeliveryEvent, Future<Void>> handler) {
            return Future.succeededFuture();
        }

        @Override
        public Future<Void> close() {
            return Future.succeededFuture();
        }
    }
}
