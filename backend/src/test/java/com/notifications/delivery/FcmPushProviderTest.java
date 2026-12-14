package com.notifications.delivery;

import com.notifications.delivery.providers.FcmPushProvider;
import com.notifications.testsupport.ProviderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class FcmPushProviderTest {

    private ProviderFixtures provider;
    private FcmPushProvider fcm;
    private final AtomicInteger tokenCalls = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        provider = ProviderFixtures.start();
        tokenCalls.set(0);
        fcm = new FcmPushProvider(HttpClient.newHttpClient(), provider.endpoint(), "project-1",
            () -> {
                tokenCalls.incrementAndGet();
                return "access-token";
            }, Duration.ofSeconds(2));
    }

    @AfterEach
    void tearDown() {
        provider.close();
    }

    @Test
    void sendsHttpV1PayloadWithBearerTokenAndNotificationId() {
        UUID id = UUID.randomUUID();
        provider.respond(200, "{\"name\":\"projects/project-1/messages/abc\"}");

        ExternalDeliveryResult result = fcm.send(ProviderFixtures.pushRequest(id))
            .toCompletionStage().toCompletableFuture().join();

        assertTrue(result.accepted());
        assertEquals("projects/project-1/messages/abc", result.providerMessageId());
        assertEquals(1, tokenCalls.get());
        ProviderFixtures.Recording request = provider.recordings().get(0);
        assertEquals("Bearer access-token", request.header("authorization"));
        assertTrue(request.body().contains("\"token\":\"device-token\""), request.body());
        assertTrue(request.body().contains("\"notificationId\":\"" + id + "\""), request.body());
    }

    @Test
    void mapsUnregisteredAndInvalidArgumentsToDestinationInvalid() {
        provider.respond(404,
            "{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");
        ExternalDeliveryResult result = fcm.send(ProviderFixtures.pushRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertTrue(result.permanent());
        assertEquals("destination_invalid", result.errorCode());

        provider.respond(400,
            "{\"error\":{\"status\":\"INVALID_ARGUMENT\",\"details\":[{\"errorCode\":\"INVALID_ARGUMENT\"}]}}");
        ExternalDeliveryResult invalid = fcm.send(ProviderFixtures.pushRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertTrue(invalid.permanent());
        assertEquals("destination_invalid", invalid.errorCode());
    }

    @Test
    void mapsTransientAuthAndRateLimitFailures() {
        provider.respond(503,
            "{\"error\":{\"status\":\"UNAVAILABLE\",\"details\":[{\"errorCode\":\"UNAVAILABLE\"}]}}");
        ExternalDeliveryResult unavailable = fcm.send(ProviderFixtures.pushRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertFalse(unavailable.permanent());
        assertEquals("provider_unavailable", unavailable.errorCode());

        provider.respond(429, "{}");
        ExternalDeliveryResult limited = fcm.send(ProviderFixtures.pushRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertFalse(limited.permanent());
        assertEquals("provider_rate_limited", limited.errorCode());

        provider.respond(401,
            "{\"error\":{\"status\":\"UNAUTHENTICATED\",\"details\":[{\"errorCode\":\"UNAUTHENTICATED\"}]}}");
        ExternalDeliveryResult auth = fcm.send(ProviderFixtures.pushRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();
        assertTrue(auth.permanent());
        assertEquals("provider_auth_failed", auth.errorCode());
    }

    @Test
    void missingTokenFailsPermanentlyWithoutSending() {
        FcmPushProvider noToken = new FcmPushProvider(HttpClient.newHttpClient(),
            provider.endpoint(), "project-1", () -> null, Duration.ofSeconds(2));

        ExternalDeliveryResult result = noToken.send(ProviderFixtures.pushRequest(UUID.randomUUID()))
            .toCompletionStage().toCompletableFuture().join();

        assertTrue(result.permanent());
        assertEquals("provider_auth_failed", result.errorCode());
        assertTrue(provider.recordings().isEmpty());
    }
}
