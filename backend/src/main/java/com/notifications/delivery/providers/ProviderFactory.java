package com.notifications.delivery.providers;

import com.notifications.config.AppConfig;
import com.notifications.delivery.ExternalDeliveryProvider;
import io.vertx.core.Vertx;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * Builds the one configured provider. There is intentionally no fallback:
 * an email failure never turns into a WebSocket or FCM delivery.
 */
public final class ProviderFactory {

    private final String kind;
    private final ExternalDeliveryProvider provider;

    public ProviderFactory(String kind, ExternalDeliveryProvider provider) {
        this.kind = kind;
        this.provider = provider;
    }

    public static ProviderFactory fromConfig(AppConfig config, Vertx vertx) {
        String kind = config.externalDeliveryProvider();
        Duration timeout = Duration.ofMillis(config.externalDeliveryAttemptTimeoutMs());
        HttpClient http = HttpClient.newBuilder()
            .connectTimeout(timeout)
            .build();
        if ("resend".equals(kind)) {
            return new ProviderFactory(kind, new ResendEmailProvider(http,
                ResendEmailProvider.DEFAULT_ENDPOINT, config.resendApiKey(),
                config.emailFromAddress(), config.emailFromName(), config.emailReplyTo(),
                timeout));
        }
        if ("fcm".equals(kind)) {
            return new ProviderFactory(kind, new FcmPushProvider(http,
                FcmPushProvider.endpointFor(config.fcmProjectId()), config.fcmProjectId(),
                FcmPushProvider.applicationDefaultCredentials(vertx), timeout));
        }
        return new ProviderFactory("none", new DisabledProvider());
    }

    public boolean active() {
        return !"none".equals(kind);
    }

    public String providerName() {
        return kind;
    }

    public ExternalDeliveryProvider provider() {
        return provider;
    }
}
