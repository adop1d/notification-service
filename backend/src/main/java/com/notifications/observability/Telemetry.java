package com.notifications.observability;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import io.vertx.ext.web.RoutingContext;

import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;

/**
 * T038: OpenTelemetry instrumentation setup for the Vert.x backend.
 * Initializes the SDK with an OTLP gRPC exporter and provides helpers to start
 * request spans and instrument WebSocket frames.
 */
public class Telemetry {

    private static OpenTelemetry openTelemetry;
    private static Tracer tracer;

    public static void init() {
        OtlpGrpcSpanExporter exporter = OtlpGrpcSpanExporter.builder().build();
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
            .build();

        openTelemetry = OpenTelemetrySdk.builder()
            .setTracerProvider(tracerProvider)
            .buildAndRegisterGlobal();

        tracer = openTelemetry.getTracer("notifications-backend", "1.0.0");
    }

    public static Tracer tracer() {
        if (tracer == null) {
            init();
        }
        return tracer;
    }

    /**
     * Wrap a routing context handler to create an HTTP server span per request.
     */
    public static void instrumentRequest(RoutingContext rc, io.vertx.core.Handler<RoutingContext> next) {
        Span span = tracer().spanBuilder("http.request")
            .setAttribute("http.method", rc.request().method().name())
            .setAttribute("http.route", rc.normalizedPath())
            .startSpan();
        try (Scope scope = span.makeCurrent()) {
            next.handle(rc);
        } catch (Throwable t) {
            span.recordException(t);
            throw t;
        } finally {
            Integer status = rc.response().getStatusCode();
            span.setAttribute("http.status_code", status != null ? status : 0);
            span.end();
        }
    }

    /**
     * Instrument a WebSocket frame received/sent for a userId.
     */
    public static Span websocketFrame(String userId, String direction, String op) {
        Span span = tracer().spanBuilder("websocket.frame")
            .setAttribute("userId", userId)
            .setAttribute("websocket.direction", direction)
            .setAttribute("websocket.op", op)
            .startSpan();
        return span;
    }
}
