package com.notifications.temporal.activities;

import com.notifications.delivery.ExternalDeliveryProvider;
import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import com.notifications.delivery.providers.DisabledProvider;
import com.notifications.delivery.providers.ProviderFactory;
import com.notifications.identity.IdentityEmailResolver;
import com.notifications.persistence.DeliveryDestinationRepository;
import com.notifications.persistence.DeliveryDestinationRepository.DestinationRow;
import com.notifications.testsupport.DestinationFixtures;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import io.vertx.core.Future;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SendExternalNotificationActivityTest {

    private static final class FakeDestinations extends DeliveryDestinationRepository {
        final AtomicReference<Optional<DestinationRow>> active = new AtomicReference<>(Optional.empty());
        final AtomicReference<UUID> invalidated = new AtomicReference<>();

        FakeDestinations() {
            super(null);
        }

        @Override
        public Future<Optional<DestinationRow>> findActive(String userId, String channel) {
            return Future.succeededFuture(active.get());
        }

        @Override
        public Future<Void> markInvalid(UUID id) {
            invalidated.set(id);
            return Future.succeededFuture();
        }
    }

    private static final class FakeProvider implements ExternalDeliveryProvider {
        final AtomicReference<ExternalDeliveryRequest> sent = new AtomicReference<>();
        ExternalDeliveryResult result = ExternalDeliveryResult.accepted("provider-id");

        @Override
        public String name() {
            return "fake";
        }

        @Override
        public Future<ExternalDeliveryResult> send(ExternalDeliveryRequest request) {
            sent.set(request);
            return Future.succeededFuture(result);
        }
    }

    private static ExternalDeliveryRequest request(String channel) {
        return new ExternalDeliveryRequest(UUID.randomUUID(), "user-1", channel, null,
            "title", "body");
    }

    @Test
    void inactiveProviderFailsWithoutResolvingDestinations() {
        FakeDestinations destinations = new FakeDestinations();
        SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
            new ProviderFactory("none", new DisabledProvider()), destinations, null);

        ExternalDeliveryResult result = activity.send(request("email"));

        assertTrue(result.permanent());
        assertEquals("provider_not_active", result.errorCode());
    }

    @Test
    void missingDestinationFailsAsDestinationMissing() {
        FakeDestinations destinations = new FakeDestinations();
        SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
            new ProviderFactory("resend", new FakeProvider()), destinations, null);

        ExternalDeliveryResult result = activity.send(request("email"));

        assertTrue(result.permanent());
        assertEquals("destination_missing", result.errorCode());
    }

    @Test
    void emailIdentityMismatchInvalidatesTheDestination() {
        FakeDestinations destinations = new FakeDestinations();
        DestinationRow row = DestinationFixtures.emailRow("user-1", "old@example.com");
        destinations.active.set(Optional.of(row));
        FakeProvider provider = new FakeProvider();
        IdentityEmailResolver resolver = userId -> Future.succeededFuture(
            Optional.of("new@example.com"));

        SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
            new ProviderFactory("resend", provider), destinations, resolver);

        ExternalDeliveryResult result = activity.send(request("email"));

        assertTrue(result.permanent());
        assertEquals("destination_invalid", result.errorCode());
        assertEquals(row.id(), destinations.invalidated.get());
        assertNull(provider.sent.get(), "no send after an identity mismatch");
    }

    @Test
    void verifiedEmailSendsToTheActiveDestination() {
        FakeDestinations destinations = new FakeDestinations();
        destinations.active.set(Optional.of(
            DestinationFixtures.emailRow("user-1", "alice@example.com")));
        FakeProvider provider = new FakeProvider();
        IdentityEmailResolver resolver = userId -> Future.succeededFuture(
            Optional.of("alice@example.com"));

        SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
            new ProviderFactory("resend", provider), destinations, resolver);

        ExternalDeliveryResult result = activity.send(request("email"));

        assertTrue(result.accepted());
        assertEquals("provider-id", result.providerMessageId());
        assertEquals("alice@example.com", provider.sent.get().destination());
    }

    @Test
    void sendSpanCarriesChannelProviderAndOutcomeWithoutPayload() {
        FakeDestinations destinations = new FakeDestinations();
        destinations.active.set(Optional.of(
            DestinationFixtures.emailRow("user-1", "alice@example.com")));
        IdentityEmailResolver resolver = userId -> Future.succeededFuture(
            Optional.of("alice@example.com"));
        List<SpanData> spans = new ArrayList<>();
        SpanExporter exporter = new SpanExporter() {
            @Override
            public io.opentelemetry.sdk.common.CompletableResultCode export(
                Collection<SpanData> batch) {
                spans.addAll(batch);
                return io.opentelemetry.sdk.common.CompletableResultCode.ofSuccess();
            }

            @Override
            public io.opentelemetry.sdk.common.CompletableResultCode flush() {
                return io.opentelemetry.sdk.common.CompletableResultCode.ofSuccess();
            }

            @Override
            public io.opentelemetry.sdk.common.CompletableResultCode shutdown() {
                return io.opentelemetry.sdk.common.CompletableResultCode.ofSuccess();
            }
        };
        SdkTracerProvider tracerProvider = SdkTracerProvider.builder()
            .addSpanProcessor(SimpleSpanProcessor.create(exporter))
            .build();
        try {
            SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
                new ProviderFactory("resend", new FakeProvider()), destinations, resolver,
                tracerProvider.get("test"));
            activity.send(request("email"));
            tracerProvider.forceFlush();

            SpanData span = spans.stream()
                .filter(s -> s.getName().equals("external.send")).findFirst().orElseThrow();
            assertEquals("email",
                span.getAttributes().get(io.opentelemetry.api.common.AttributeKey.stringKey(
                    "notification.channel")));
            assertEquals("fake",
                span.getAttributes().get(io.opentelemetry.api.common.AttributeKey.stringKey(
                    "provider.name")));
            assertEquals("succeeded",
                span.getAttributes().get(io.opentelemetry.api.common.AttributeKey.stringKey(
                    "delivery.outcome")));
            assertFalse(span.getAttributes().asMap().values().stream()
                .anyMatch(v -> v.toString().contains("alice@example.com")));
        } finally {
            tracerProvider.close();
        }
    }

    @Test
    void identityLookupFailureIsTransient() {
        FakeDestinations destinations = new FakeDestinations();
        destinations.active.set(Optional.of(
            DestinationFixtures.emailRow("user-1", "alice@example.com")));
        IdentityEmailResolver resolver = userId -> Future.failedFuture("boom");

        SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
            new ProviderFactory("resend", new FakeProvider()), destinations, resolver);

        ExternalDeliveryResult result = activity.send(request("email"));

        assertFalse(result.permanent());
        assertEquals("identity_lookup_failed", result.errorCode());
    }

    @Test
    void webpushSkipsEmailIdentityChecks() {
        FakeDestinations destinations = new FakeDestinations();
        destinations.active.set(Optional.of(new DeliveryDestinationRepository.DestinationRow(
            UUID.randomUUID(), "user-1", "webpush", "device-token", "***token", "active",
            java.time.Instant.now())));
        FakeProvider provider = new FakeProvider();

        SendExternalNotificationActivity activity = new SendExternalNotificationActivity(
            new ProviderFactory("fcm", provider), destinations, null);

        ExternalDeliveryResult result = activity.send(request("webpush"));

        assertTrue(result.accepted());
        assertEquals("device-token", provider.sent.get().destination());
    }
}
