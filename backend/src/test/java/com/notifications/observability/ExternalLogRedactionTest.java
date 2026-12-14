package com.notifications.observability;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ExternalLogRedactionTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void externalDeliveryLogsCarryOperationFieldsButNeverPayloadOrCredentials()
        throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PrintStream original = System.out;
        StructuredLogger logger = new StructuredLogger("notifications");
        try {
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
            logger.info("external_delivery_failed",
            "notificationId", "n-1",
            "channel", "email",
            "provider", "resend",
            "attempt", 2,
            "outcome", "failed",
            "errorCode", "provider_rejected",
            "durationMs", 123,
            "title", "Secret title",
            "body", "Secret body",
            "email", "alice@example.com",
            "destination", "alice@example.com",
            "token", "device-token",
            "authorization", "Bearer abc");
        } finally {
            System.setOut(original);
        }

        JsonNode line = MAPPER.readTree(out.toString(StandardCharsets.UTF_8).trim());
        assertEquals("n-1", line.get("notificationId").asText());
        assertEquals("email", line.get("channel").asText());
        assertEquals("resend", line.get("provider").asText());
        assertEquals(2, line.get("attempt").asInt());
        assertEquals("provider_rejected", line.get("errorCode").asText());

        String raw = out.toString(StandardCharsets.UTF_8);
        assertFalse(raw.contains("Secret title"));
        assertFalse(raw.contains("Secret body"));
        assertFalse(raw.contains("alice@example.com"));
        assertFalse(raw.contains("device-token"));
        assertFalse(raw.contains("Bearer abc"));
    }
}
