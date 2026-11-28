package com.notifications.observability;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * T039: Structured JSON logging to Cloud Logging / Loki format.
 * Emits one-line JSON log records with timestamp, level, message, and optional fields.
 */
public class StructuredLogger {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter FMT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX")
            .withZone(ZoneOffset.UTC);

    private final String service;

    public StructuredLogger(String service) {
        this.service = service;
    }

    public void info(String message, Object... fields) {
        log("INFO", message, fields);
    }

    public void error(String message, Throwable t, Object... fields) {
        ObjectNode record = buildRecord("ERROR", message, fields);
        record.put("error_type", t != null ? t.getClass().getName() : null);
        record.put("error_message", t != null ? t.getMessage() : null);
        record.put("stack_trace", t != null ? stackTrace(t) : null);
        System.out.println(record.toString());
    }

    public void warn(String message, Object... fields) {
        log("WARN", message, fields);
    }

    private void log(String level, String message, Object[] fields) {
        ObjectNode record = buildRecord(level, message, fields);
        System.out.println(record.toString());
    }

    private ObjectNode buildRecord(String level, String message, Object[] fields) {
        ObjectNode record = MAPPER.createObjectNode();
        record.put("timestamp", FMT.format(Instant.now()));
        record.put("level", level);
        record.put("service", service);
        record.put("message", message);
        if (fields != null) {
            for (int i = 0; i + 1 < fields.length; i += 2) {
                Object key = fields[i];
                Object value = fields[i + 1];
                if (key != null) {
                    record.put(String.valueOf(key), String.valueOf(value));
                }
            }
        }
        return record;
    }

    private static String stackTrace(Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }
}
