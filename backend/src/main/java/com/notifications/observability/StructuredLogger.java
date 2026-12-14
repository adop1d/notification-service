package com.notifications.observability;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;

import java.time.Instant;
import java.util.Locale;

/**
 * One-line JSON logging with the service/env contract and redaction of
 * credentials, raw user identifiers, and notification content.
 */
public class StructuredLogger {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String REDACTED = "[REDACTED]";

    private final String service;
    private final String env;

    public StructuredLogger(String service) {
        this(service, System.getenv().getOrDefault("APP_ENV", "local"));
    }

    public StructuredLogger(String service, String env) {
        this.service = service;
        this.env = env;
    }

    public void info(String message, Object... fields) {
        log("INFO", message, null, fields);
    }

    public void warn(String message, Object... fields) {
        log("WARN", message, null, fields);
    }

    public void error(String message, Throwable error, Object... fields) {
        log("ERROR", message, error, fields);
    }

    private void log(String severity, String message, Throwable error, Object[] fields) {
        ObjectNode record = MAPPER.createObjectNode();
        record.put("timestamp", Instant.now().toString());
        record.put("severity", severity);
        record.put("service", service);
        record.put("env", env);
        record.put("message", message);

        SpanContext context = Span.current().getSpanContext();
        if (context.isValid()) {
            record.put("trace_id", context.getTraceId());
            record.put("span_id", context.getSpanId());
        }

        if (fields != null) {
            for (int i = 0; i + 1 < fields.length; i += 2) {
                Object key = fields[i];
                if (key != null) {
                    putField(record, String.valueOf(key), fields[i + 1]);
                }
            }
        }

        if (error != null) {
            record.put("error_type", error.getClass().getName());
            record.put("error_message", sanitize(error.getMessage()));
            record.put("stack_trace", stackTrace(error));
        }
        System.out.println(record);
    }

    private static void putField(ObjectNode record, String key, Object value) {
        if (isSensitive(key)) {
            record.put(key, REDACTED);
        } else if (value == null) {
            record.putNull(key);
        } else if (value instanceof Number || value instanceof Boolean) {
            record.set(key, MAPPER.valueToTree(value));
        } else {
            record.put(key, String.valueOf(value));
        }
    }

    private static boolean isSensitive(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.equals("userid") || lower.equals("user_id") || lower.equals("email")
            || lower.equals("displayname") || lower.equals("display_name")
            || lower.equals("title") || lower.equals("body")
            || lower.equals("destination") || lower.equals("destination_value")
            || lower.equals("recipient") || lower.equals("authorization")
            || lower.equals("cookie")
            || lower.equals("idempotency-key") || lower.equals("idempotency_key")
            || lower.endsWith("_password") || lower.endsWith("_secret")
            || lower.contains("token");
    }

    private static String stackTrace(Throwable error) {
        StringBuilder trace = new StringBuilder();
        trace.append(error.getClass().getName()).append('\n');
        for (StackTraceElement element : error.getStackTrace()) {
            trace.append("\tat ").append(element).append('\n');
        }
        return trace.toString();
    }

    private static String sanitize(String message) {
        return message == null ? null : message
            .replaceAll("(?i)(password|secret|token|authorization|cookie)([=:]\\s*)\\S+",
                "$1$2" + REDACTED);
    }
}
