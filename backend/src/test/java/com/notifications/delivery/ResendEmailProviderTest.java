package com.notifications.delivery;

import com.notifications.delivery.providers.ResendEmailProvider;
import com.notifications.testsupport.ProviderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ResendEmailProviderTest {

    private ProviderFixtures provider;
    private ResendEmailProvider resend;

    @BeforeEach
    void setUp() throws Exception {
        provider = ProviderFixtures.start();
        resend = new ResendEmailProvider(HttpClient.newHttpClient(), provider.endpoint(),
            "secret-key", "notifications@example.com", "Notifications", "reply@example.com",
            Duration.ofSeconds(2));
    }

    @AfterEach
    void tearDown() {
        provider.close();
    }

    @Test
    void sendsRequestWithStableIdempotencyKeyAndEscapedHtml() {
        UUID id = UUID.randomUUID();
        provider.respond(200, "{\"id\":\"email-123\"}");

        ExternalDeliveryResult result = resend.send(ProviderFixtures.emailRequest(id))
            .toCompletionStage().toCompletableFuture().join();

        assertTrue(result.accepted());
        assertEquals("email-123", result.providerMessageId());
        ProviderFixtures.Recording request = provider.recordings().get(0);
        assertEquals("POST", request.method());
        assertEquals("Bearer secret-key", request.header("authorization"));
        assertEquals(id.toString(), request.header("idempotency-key"));
        String body = request.body();
        assertTrue(body.contains("\"to\":[\"alice@example.com\"]"), body);
        assertTrue(body.contains("Notifications <notifications@example.com>"), body);
        assertTrue(body.contains("Reminder <today>"), "subject stays plain text");
        assertTrue(body.contains("Line one<br>"), "newlines become br");
        assertTrue(body.contains("Line two &amp; more"), "html body is escaped");
        assertTrue(body.contains("\"reply_to\":\"reply@example.com\""), body);
    }

    @Test
    void retriesKeepTheNotificationIdAsIdempotencyKey() {
        UUID id = UUID.randomUUID();
        provider.respond(200, "{}");

        resend.send(ProviderFixtures.emailRequest(id)).toCompletionStage().toCompletableFuture().join();
        resend.send(ProviderFixtures.emailRequest(id)).toCompletionStage().toCompletableFuture().join();

        assertEquals(2, provider.recordings().size());
        assertEquals(id.toString(), provider.recordings().get(0).header("idempotency-key"));
        assertEquals(id.toString(), provider.recordings().get(1).header("idempotency-key"));
    }

    @Test
    void mapsPermanentAndTransientFailures() {
        provider.respond(401, "{\"message\":\"alice@example.com bad key\"}");
        ExternalDeliveryResult auth = resend.send(ProviderFixtures.emailRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertTrue(auth.permanent());
        assertEquals("provider_auth_failed", auth.errorCode());
        assertFalse(auth.message().contains("alice@example.com"), "raw body must never surface");

        provider.respond(429, "{\"message\":\"slow down\"}");
        ExternalDeliveryResult limited = resend.send(ProviderFixtures.emailRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertFalse(limited.permanent());
        assertEquals("provider_rate_limited", limited.errorCode());

        provider.respond(500, "{\"message\":\"boom\"}");
        ExternalDeliveryResult down = resend.send(ProviderFixtures.emailRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertFalse(down.permanent());
        assertEquals("provider_unavailable", down.errorCode());

        provider.respond(422, "{\"message\":\"alice@example.com rejected\"}");
        ExternalDeliveryResult rejected = resend.send(ProviderFixtures.emailRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertTrue(rejected.permanent());
        assertEquals("provider_rejected", rejected.errorCode());
        assertFalse(rejected.message().contains("alice@example.com"));
    }
}
