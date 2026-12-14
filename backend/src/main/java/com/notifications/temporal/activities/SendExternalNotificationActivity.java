package com.notifications.temporal.activities;

import com.notifications.delivery.ExternalDeliveryProvider;
import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import com.notifications.delivery.providers.ProviderFactory;
import com.notifications.identity.IdentityEmailResolver;
import com.notifications.observability.MetricsRegistry;
import com.notifications.observability.StructuredLogger;
import com.notifications.persistence.DeliveryDestinationRepository;
import com.notifications.persistence.DeliveryDestinationRepository.DestinationRow;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

import java.util.Optional;

/**
 * Resolves the active destination, enforces email identity integrity, then asks
 * the configured provider to send. Never falls back to another channel.
 */
public class SendExternalNotificationActivity
    implements SendExternalNotificationActivityIntf {

    private final ProviderFactory providerFactory;
    private final DeliveryDestinationRepository destinations;
    private final IdentityEmailResolver identityResolver;
    private final Tracer tracer;
    private final StructuredLogger log = new StructuredLogger("external-delivery");
    private final MetricsRegistry metrics = MetricsRegistry.instance();

    public SendExternalNotificationActivity(ProviderFactory providerFactory,
                                            DeliveryDestinationRepository destinations,
                                            IdentityEmailResolver identityResolver) {
        this(providerFactory, destinations, identityResolver,
            GlobalOpenTelemetry.getTracer("notifications"));
    }

    public SendExternalNotificationActivity(ProviderFactory providerFactory,
                                            DeliveryDestinationRepository destinations,
                                            IdentityEmailResolver identityResolver,
                                            Tracer tracer) {
        this.providerFactory = providerFactory;
        this.destinations = destinations;
        this.identityResolver = identityResolver;
        this.tracer = tracer;
    }

    @Override
    public ExternalDeliveryResult send(ExternalDeliveryRequest request) {
        if (providerFactory == null || !providerFactory.active()) {
            return ExternalDeliveryResult.permanentFailure("provider_not_active",
                "external delivery provider is not active");
        }

        Optional<DestinationRow> active;
        try {
            active = destinations.findActive(request.userId(), request.channel())
                .toCompletionStage().toCompletableFuture().join();
        } catch (RuntimeException e) {
            return ExternalDeliveryResult.transientFailure("provider_unavailable",
                "destination lookup failed");
        }
        if (active.isEmpty()) {
            return ExternalDeliveryResult.permanentFailure("destination_missing",
                "no active destination for this channel");
        }
        DestinationRow row = active.get();

        if ("email".equals(request.channel())) {
            ExternalDeliveryResult integrity = checkEmailIdentity(request, row);
            if (integrity != null) {
                return integrity;
            }
        }

        ExternalDeliveryProvider provider = providerFactory.provider();
        try {
            ExternalDeliveryRequest resolved = new ExternalDeliveryRequest(
                request.notificationId(), request.userId(), request.channel(),
                row.destinationValue(), request.title(), request.body());
            log.info("external_delivery_started",
                "notificationId", request.notificationId().toString(),
                "channel", request.channel(),
                "provider", provider.name());
            long started = System.nanoTime();
            Span span = tracer.spanBuilder("external.send")
                .setAttribute("notification.channel", request.channel())
                .setAttribute("provider.name", provider.name())
                .startSpan();
            try (Scope ignored = span.makeCurrent()) {
                ExternalDeliveryResult result = provider.send(resolved)
                    .toCompletionStage().toCompletableFuture().join();
                record(span, result);
                long durationMs = (System.nanoTime() - started) / 1_000_000;
                metrics.recordExternalDeliveryLatencyMillis(request.channel(),
                    provider.name(), durationMs);
                metrics.incrementExternalDelivery(request.channel(), provider.name(),
                    result.accepted() ? "succeeded" : "failed", result.errorCode());
                log.info(result.accepted() ? "external_delivery_succeeded"
                        : "external_delivery_failed",
                    "notificationId", request.notificationId().toString(),
                    "channel", request.channel(),
                    "provider", provider.name(),
                    "outcome", result.accepted() ? "succeeded" : "failed",
                    "errorCode", result.errorCode(),
                    "durationMs", durationMs);
                return result;
            } catch (RuntimeException e) {
                span.setAttribute("delivery.outcome", "failed");
                span.setAttribute("error.code", "provider_unavailable");
                return ExternalDeliveryResult.transientFailure("provider_unavailable",
                    "provider call failed");
            } finally {
                span.end();
            }
        } catch (RuntimeException e) {
            return ExternalDeliveryResult.transientFailure("provider_unavailable",
                "provider call failed");
        }
    }

    private ExternalDeliveryResult checkEmailIdentity(ExternalDeliveryRequest request,
                                                      DestinationRow row) {
        if (identityResolver == null) {
            return ExternalDeliveryResult.permanentFailure("identity_lookup_failed",
                "identity lookup is unavailable");
        }
        Optional<String> verified;
        try {
            verified = identityResolver.resolveVerifiedEmail(request.userId())
                .toCompletionStage().toCompletableFuture().join();
        } catch (RuntimeException e) {
            return ExternalDeliveryResult.transientFailure("identity_lookup_failed",
                "identity lookup failed");
        }
        if (verified.isEmpty()) {
            markInvalid(row);
            return ExternalDeliveryResult.permanentFailure("destination_invalid",
                "email is no longer verified");
        }
        if (!verified.get().equalsIgnoreCase(row.destinationValue())) {
            markInvalid(row);
            return ExternalDeliveryResult.permanentFailure("destination_invalid",
                "email consent no longer matches the account");
        }
        return null;
    }

    private static void record(Span span, ExternalDeliveryResult result) {
        span.setAttribute("delivery.outcome", result.accepted() ? "succeeded" : "failed");
        if (result.errorCode() != null) {
            span.setAttribute("error.code", result.errorCode());
        }
    }

    private void markInvalid(DestinationRow row) {
        destinations.markInvalid(row.id()).toCompletionStage().toCompletableFuture().join();
        metrics.incrementDestinationInvalid(row.channel(), "invalid");
        log.warn("destination_invalidated", "channel", row.channel(), "reason", "invalid");
    }
}
