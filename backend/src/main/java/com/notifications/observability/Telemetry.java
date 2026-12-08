package com.notifications.observability;

import com.notifications.config.AppConfig;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.exporter.otlp.trace.OtlpGrpcSpanExporter;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * Owns the single OpenTelemetry SDK. The SDK is no-op locally when no OTLP
 * endpoint is configured; in the cloud it exports asynchronously through a
 * bounded batch queue and never blocks request threads.
 */
public final class Telemetry {

    private static final AttributeKey<String> NOTIFICATION_ID =
        AttributeKey.stringKey("notification.id");
    private static final AttributeKey<String> MESSAGING_SYSTEM =
        AttributeKey.stringKey("messaging.system");
    private static final AttributeKey<String> MESSAGING_DESTINATION =
        AttributeKey.stringKey("messaging.destination.name");
    private static final AttributeKey<Long> DELIVERY_ATTEMPT =
        AttributeKey.longKey("delivery.attempt");
    private static final AttributeKey<String> DB_SYSTEM =
        AttributeKey.stringKey("db.system");
    private static final AttributeKey<String> DB_OPERATION =
        AttributeKey.stringKey("db.operation.name");
    private static final AttributeKey<String> DB_COLLECTION =
        AttributeKey.stringKey("db.collection.name");

    private final OpenTelemetrySdk sdk;
    private final OpenTelemetry openTelemetry;
    private final Tracer tracer;
    private final boolean enabled;
    private final boolean batchExport;
    private final int maxQueueSize;
    private static volatile Telemetry current;

    private Telemetry(OpenTelemetrySdk sdk, OpenTelemetry openTelemetry, Tracer tracer,
                      boolean enabled, boolean batchExport, int maxQueueSize) {
        this.sdk = sdk;
        this.openTelemetry = openTelemetry;
        this.tracer = tracer;
        this.enabled = enabled;
        this.batchExport = batchExport;
        this.maxQueueSize = maxQueueSize;
    }

    public static Telemetry current() {
        return current;
    }

    public static Telemetry initialize(AppConfig config) {
        Telemetry telemetry;
        if (config.otelExporterOtlpEndpoint().isBlank()) {
            telemetry = noop();
        } else {
            try {
                OtlpGrpcSpanExporter exporter = OtlpGrpcSpanExporter.builder()
                    .setEndpoint(config.otelExporterOtlpEndpoint())
                    .setTimeout(Duration.ofMillis(config.otelExporterOtlpTimeoutMs()))
                    .build();
                telemetry = create(config, exporter, true);
            } catch (RuntimeException e) {
                // Telemetry failure must never stop request serving.
                System.err.println("Telemetry initialization failed: " + sanitize(e.getMessage()));
                telemetry = noop();
            }
        }
        current = telemetry;
        return telemetry;
    }

    static Telemetry initialize(AppConfig config, SpanExporter exporter) {
        Telemetry telemetry = create(config, exporter, true);
        current = telemetry;
        return telemetry;
    }

    static Telemetry initialize(java.util.Map<String, String> environment, SpanExporter exporter) {
        return initialize(AppConfig.fromEnvironment(environment), exporter);
    }

    private static Telemetry create(AppConfig config, SpanExporter exporter, boolean batch) {
        SdkTracerProvider provider = SdkTracerProvider.builder()
            .setResource(Resource.builder()
                .put(AttributeKey.stringKey("service.name"), config.otelServiceName())
                .put(AttributeKey.stringKey("service.version"), config.otelServiceVersion())
                .put(AttributeKey.stringKey("deployment.environment"), config.appEnv())
                .put(AttributeKey.stringKey("cloud.provider"), "gcp")
                .build())
            .addSpanProcessor(BatchSpanProcessor.builder(exporter)
                .setMaxQueueSize(config.otelBspMaxQueueSize())
                .build())
            .build();
        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
            .setTracerProvider(provider)
            .build();
        return new Telemetry(sdk, sdk, sdk.getTracer("notification-backend"),
            true, batch, config.otelBspMaxQueueSize());
    }

    private static Telemetry noop() {
        OpenTelemetry noop = OpenTelemetry.noop();
        return new Telemetry(null, noop, noop.getTracer("notification-backend"),
            false, false, 0);
    }

    public OpenTelemetry openTelemetry() {
        return openTelemetry;
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean batchExport() {
        return batchExport;
    }

    public int maxQueueSize() {
        return maxQueueSize;
    }

    public Tracer tracer() {
        return tracer;
    }

    /** Inject the active W3C trace context into headers or message attributes. */
    public void injectTraceContext(Map<String, String> carrier) {
        W3CTraceContextPropagator.getInstance().inject(Context.current(), carrier,
            (map, key, value) -> map.put(key, value));
    }

    /** Extract a W3C trace context from headers or message attributes. */
    public Context extractTraceContext(Map<String, String> carrier) {
        return W3CTraceContextPropagator.getInstance().extract(Context.current(), carrier,
            new io.opentelemetry.context.propagation.TextMapGetter<Map<String, String>>() {
                @Override
                public Iterable<String> keys(Map<String, String> map) {
                    return map.keySet();
                }

                @Override
                public String get(Map<String, String> map, String key) {
                    return map.get(key);
                }
            });
    }

    public void flush() {
        if (sdk != null) {
            sdk.getSdkTracerProvider().forceFlush().join(10, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    public void shutdown() {
        if (sdk != null) {
            sdk.close();
        }
    }

    public Span startHttpServerSpan(String method, String route, String scheme,
                                    String serverAddress) {
        return tracer.spanBuilder("http.server " + method + " " + route)
            .setAttribute("http.request.method", method)
            .setAttribute("http.route", route)
            .setAttribute("url.scheme", scheme)
            .setAttribute("server.address", serverAddress)
            .startSpan();
    }

    public Span startWebSocketConnectionSpan() {
        return tracer.spanBuilder("websocket.connection").startSpan();
    }

    public Span startWebSocketDeliverySpan(UUID notificationId) {
        return tracer.spanBuilder("websocket.delivery")
            .setAttribute(NOTIFICATION_ID, notificationId.toString())
            .startSpan();
    }

    public Span startPubSubPublishSpan(String topic, UUID notificationId, int attempt) {
        return pubSubSpan("pubsub.publish " + topic, topic, notificationId, attempt);
    }

    public Span startPubSubConsumeSpan(String topic, UUID notificationId, int attempt) {
        return pubSubSpan("pubsub.consume " + topic, topic, notificationId, attempt)
            .setAttribute("messaging.operation", "process");
    }

    private Span pubSubSpan(String name, String topic, UUID notificationId, int attempt) {
        return tracer.spanBuilder(name)
            .setAttribute(MESSAGING_SYSTEM, "google_pubsub")
            .setAttribute(MESSAGING_DESTINATION, topic)
            .setAttribute(NOTIFICATION_ID, notificationId.toString())
            .setAttribute(DELIVERY_ATTEMPT, (long) attempt)
            .startSpan();
    }

    public Span startDatabaseSpan(String operation, String table) {
        return tracer.spanBuilder("db." + operation + " " + table)
            .setAttribute(DB_SYSTEM, "postgresql")
            .setAttribute(DB_OPERATION, operation)
            .setAttribute(DB_COLLECTION, table)
            .startSpan();
    }

    private static String sanitize(String value) {
        return value == null ? "" : value
            .replaceAll("(?i)(password|secret|token)([=:]\\s*)\\S+", "$1$2[REDACTED]");
    }
}
