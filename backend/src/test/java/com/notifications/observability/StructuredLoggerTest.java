package com.notifications.observability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Asserts the one-line JSON log contract and every redaction rule required by
 * contracts/telemetry.md.
 */
class StructuredLoggerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void emitsTheRequiredFieldsAsOneJsonLine() throws Exception {
        StructuredLogger logger = new StructuredLogger("notification-backend", "production");

        JsonNode record = capture(() -> logger.info("started",
            "notification_id", "notification-1",
            "http.method", "GET",
            "http.route", "/health",
            "http.status_code", 200,
            "duration_ms", 12));

        assertEquals("INFO", record.get("severity").asText());
        assertEquals("notification-backend", record.get("service").asText());
        assertEquals("production", record.get("env").asText());
        assertEquals("started", record.get("message").asText());
        assertEquals("notification-1", record.get("notification_id").asText());
        assertEquals("GET", record.get("http.method").asText());
        assertEquals("/health", record.get("http.route").asText());
        assertNotNull(Instant.parse(record.get("timestamp").asText()),
            "timestamp must be RFC3339 UTC");
        assertNotNull(record.get("duration_ms"));
    }

    @Test
    void redactsCredentialsUserIdentifiersAndNotificationContent() throws Exception {
        StructuredLogger logger = new StructuredLogger("notification-backend", "production");

        JsonNode record = capture(() -> logger.info("delivery",
            "notification_id", "notification-1",
            "userId", "user-123",
            "email", "person@example.com",
            "displayName", "Person Name",
            "title", "Private title",
            "body", "Private body",
            "Authorization", "Bearer token-value",
            "Cookie", "session=cookie-value",
            "Idempotency-Key", "idem-value",
            "DB_PASSWORD", "db-password-value",
            "API_SECRET", "api-secret-value"));

        for (String field : new String[] {"userId", "email", "displayName", "title", "body",
            "Authorization", "Cookie", "Idempotency-Key", "DB_PASSWORD", "API_SECRET"}) {
            assertEquals("[REDACTED]", record.get(field).asText(),
                field + " must be redacted");
        }
        assertEquals("notification-1", record.get("notification_id").asText());

        String line = record.toString();
        for (String secret : new String[] {"user-123", "person@example.com", "Person Name",
            "Private title", "Private body", "token-value", "cookie-value", "idem-value",
            "db-password-value", "api-secret-value"}) {
            assertFalse(line.contains(secret), "log line leaked " + secret);
        }
    }

    @Test
    void errorRecordsDoNotLeakSecretsFromTheExceptionMessage() throws Exception {
        StructuredLogger logger = new StructuredLogger("notification-backend", "production");
        IllegalStateException failure =
            new IllegalStateException("connection failed POSTGRES_PASSWORD=super-secret");

        JsonNode record = capture(() -> logger.error("delivery failed", failure,
            "notification_id", "notification-1"));

        assertEquals("ERROR", record.get("severity").asText());
        assertEquals(IllegalStateException.class.getName(), record.get("error_type").asText());
        assertNotNull(record.get("stack_trace"));
        assertFalse(record.toString().contains("super-secret"),
            "the exception message must be sanitized");
        assertEquals("notification-1", record.get("notification_id").asText());
    }

    @Test
    void includesTraceAndSpanIdsFromTheCurrentSpan() throws Exception {
        StructuredLogger logger = new StructuredLogger("notification-backend", "production");
        OpenTelemetrySdk sdk = OpenTelemetrySdk.builder().build();
        Span span = sdk.getTracer("test").spanBuilder("operation").startSpan();

        JsonNode record;
        try (Scope ignored = span.makeCurrent()) {
            record = capture(() -> logger.info("inside span"));
        } finally {
            span.end();
            sdk.close();
        }

        assertEquals(span.getSpanContext().getTraceId(), record.get("trace_id").asText());
        assertEquals(span.getSpanContext().getSpanId(), record.get("span_id").asText());
    }

    @Test
    void omitsTraceFieldsWhenNoSpanIsActive() throws Exception {
        StructuredLogger logger = new StructuredLogger("notification-backend", "local");

        JsonNode record = capture(() -> logger.info("no span"));

        assertNull(record.get("trace_id"));
        assertNull(record.get("span_id"));
    }

    private static JsonNode capture(Runnable action) throws Exception {
        PrintStream original = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(output, true, StandardCharsets.UTF_8)) {
            System.setOut(capture);
            action.run();
        } finally {
            System.setOut(original);
        }
        String line = output.toString(StandardCharsets.UTF_8).trim();
        assertFalse(line.contains("\n"), "logger must emit one line per record");
        assertTrue(line.startsWith("{"), "logger must emit JSON: " + line);
        return MAPPER.readTree(line);
    }
}
