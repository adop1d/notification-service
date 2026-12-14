package com.notifications.delivery.providers;

import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in live check against the real Resend API. Skipped unless
 * RESEND_API_KEY and RESEND_TEST_TO are set; use the test sender
 * onboarding@resend.dev and send only to the Resend account email.
 */
class ResendEmailProviderLiveTest {

    @Test
    void sendsThroughRealResendApiWhenCredentialsAreSet() {
        String apiKey = System.getenv("RESEND_API_KEY");
        String to = System.getenv("RESEND_TEST_TO");
        Assumptions.assumeTrue(
            apiKey != null && !apiKey.isBlank() && to != null && !to.isBlank(),
            "set RESEND_API_KEY and RESEND_TEST_TO to run the live Resend check");

        String from = valueOrDefault("EMAIL_FROM_ADDRESS", "onboarding@resend.dev");
        String fromName = valueOrDefault("EMAIL_FROM_NAME", "Notifications");
        ResendEmailProvider provider = new ResendEmailProvider(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
            ResendEmailProvider.DEFAULT_ENDPOINT,
            apiKey,
            from,
            fromName,
            null,
            Duration.ofSeconds(20));

        ExternalDeliveryResult result = provider.send(new ExternalDeliveryRequest(
                UUID.randomUUID(),
                "resend-live-test",
                "email",
                to,
                "Resend live test",
                "Provider smoke test from the notification service."))
            .toCompletionStage().toCompletableFuture().join();

        assertTrue(result.accepted(), () -> "Resend rejected the live test: " + result.errorCode());
        assertNotNull(result.providerMessageId(), "Resend should return a message id");
    }

    private static String valueOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
