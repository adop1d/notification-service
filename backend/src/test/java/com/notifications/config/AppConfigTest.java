package com.notifications.config;

import com.notifications.testsupport.EnvFixtures;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests for the single startup configuration read. The environment
 * fixtures cover the valid production/local cases and one file per failure
 * class described in contracts/configuration.md.
 */
class AppConfigTest {

    @Test
    void loadsCompleteProductionConfiguration() {
        AppConfig config = AppConfig.fromEnvironment(EnvFixtures.production());

        assertAll(
            () -> assertEquals("production", config.appEnv()),
            () -> assertEquals("api", config.serviceRole()),
            () -> assertEquals(8080, config.httpPort()),
            () -> assertEquals("info", config.logLevel()),
            () -> assertEquals(30, config.shutdownGraceSeconds()),
            () -> assertEquals("jdbc:postgresql://10.20.0.3:5432/notifications?sslmode=verify-full",
                config.postgresUrl()),
            () -> assertEquals("notifications", config.postgresUser()),
            () -> assertEquals("runtime-secret-value", config.postgresPassword()),
            () -> assertEquals("src/test/resources/config/test-ca.pem",
                config.postgresSslRootCertPath()),
            () -> assertEquals(10, config.dbPoolMaxSize()),
            () -> assertEquals(2, config.dbPoolMinIdle()),
            () -> assertEquals("temporal-frontend.temporal.svc.cluster.local:7233",
                config.temporalAddress()),
            () -> assertEquals("notifications", config.temporalNamespace()),
            () -> assertTrue(config.temporalTlsEnabled()),
            () -> assertEquals("src/test/resources/config/test-temporal-cert.pem",
                config.temporalTlsCertPath()),
            () -> assertEquals("src/test/resources/config/test-temporal-key.pem",
                config.temporalTlsKeyPath()),
            () -> assertEquals("src/test/resources/config/test-temporal-ca.pem",
                config.temporalTlsCaPath()),
            () -> assertEquals(1000, config.retryInitialBackoffMs()),
            () -> assertEquals(20, config.workerMaxConcurrentActivities()),
            () -> assertEquals(10, config.workerMaxConcurrentWorkflowTasks()),
            () -> assertEquals("identity-platform", config.authMode()),
            () -> assertEquals("https://securetoken.google.com/notifications-prod",
                config.authIssuer()),
            () -> assertEquals("notifications-prod", config.authAudience()),
            () -> assertEquals(
                "https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com",
                config.authJwksUrl()),
            () -> assertEquals(
                List.of("https://app.notifications-prod.dev", "https://admin.notifications-prod.dev"),
                config.corsAllowedOrigins()),
            () -> assertEquals("pubsub", config.deliveryTransport()),
            () ->assertEquals("notifications-prod", config.pubsubProjectId()),
            () -> assertEquals("notification-delivery", config.pubsubTopic()),
            () -> assertEquals("ws-delivery", config.pubsubSubscriptionPrefix()),
            () -> assertEquals(30, config.pubsubAckDeadlineSeconds()),
            () -> assertEquals(600, config.pubsubMessageRetentionSeconds()),
            () -> assertEquals(86400, config.pubsubSubscriptionTtlSeconds()),
            () -> assertEquals("http://otel-collector.observability.svc.cluster.local:4317",
                config.otelExporterOtlpEndpoint()),
            () -> assertEquals("notification-backend", config.otelServiceName()),
            () -> assertEquals("test-sha", config.otelServiceVersion()),
            () -> assertEquals("parentbased_always_on", config.otelTracesSampler()),
            () -> assertEquals(3000, config.otelExporterOtlpTimeoutMs()),
            () -> assertEquals(2048, config.otelBspMaxQueueSize()),
            () -> assertEquals(60, config.rateLimitRequestsPerMinute()),
            () -> assertEquals(120, config.rateLimitIpRequestsPerMinute()),
            () -> assertEquals(20, config.rateLimitBurst()),
            () -> assertEquals(10, config.wsHandshakeRatePerMinute()),
            () -> assertEquals(1, config.wsMaxConnectionsPerUser()),
            () -> assertEquals(300, config.wsIdleTimeoutSeconds()),
            () -> assertEquals(65536, config.wsMaxFrameBytes()),
            () -> assertEquals(262144, config.wsMaxMessageBytes()),
            () -> assertEquals("none", config.externalDeliveryProvider()),
            () -> assertEquals(5, config.externalDeliveryMaxAttempts()),
            () -> assertEquals(10000, config.externalDeliveryAttemptTimeoutMs()),
            () -> assertEquals(1000, config.externalDeliveryBackoffMs()),
            () -> assertEquals("", config.resendApiKey()),
            () -> assertEquals("", config.emailFromAddress()),
            () -> assertEquals("Notifications", config.emailFromName()),
            () -> assertEquals("", config.emailReplyTo()),
            () -> assertEquals("", config.fcmProjectId()),
            () -> assertEquals("", config.fcmVapidPublicKey())
        );
    }

    @Test
    void localFixtureAppliesOnlyDocumentedLocalDefaults() {
        AppConfig config = AppConfig.fromEnvironment(EnvFixtures.local());

        assertAll(
            () -> assertEquals("local", config.appEnv()),
            () -> assertEquals("all", config.serviceRole()),
            () -> assertEquals(8080, config.httpPort()),
            () -> assertEquals("info", config.logLevel()),
            () -> assertEquals(30, config.shutdownGraceSeconds()),
            () -> assertEquals("jdbc:postgresql://localhost:5432/notifications?sslmode=disable",
                config.postgresUrl()),
            () -> assertEquals("notifications", config.postgresUser()),
            () -> assertEquals("notifications", config.postgresPassword()),
            () -> assertEquals("", config.postgresSslRootCertPath()),
            () -> assertEquals(10, config.dbPoolMaxSize()),
            () -> assertEquals(2, config.dbPoolMinIdle()),
            () -> assertEquals("localhost:7233", config.temporalAddress()),
            () -> assertEquals("default", config.temporalNamespace()),
            () -> assertFalse(config.temporalTlsEnabled()),
            () -> assertEquals("disabled", config.authMode()),
            () -> assertEquals("", config.authIssuer()),
            () -> assertEquals("", config.authAudience()),
            () -> assertEquals("", config.authJwksUrl()),
            () -> assertEquals(List.of("http://localhost:5173", "http://localhost:3000"),
                config.corsAllowedOrigins()),
            () -> assertEquals("inmemory", config.deliveryTransport()),
            () -> assertEquals("", config.pubsubProjectId()),
            () -> assertEquals("notification-delivery", config.pubsubTopic()),
            () -> assertEquals("ws-delivery", config.pubsubSubscriptionPrefix()),
            () -> assertEquals(600, config.pubsubMessageRetentionSeconds()),
            () -> assertEquals("", config.otelExporterOtlpEndpoint()),
            () -> assertEquals("notification-backend", config.otelServiceName()),
            () -> assertEquals("dev", config.otelServiceVersion()),
            () -> assertEquals(3000, config.otelExporterOtlpTimeoutMs()),
            () -> assertEquals(2048, config.otelBspMaxQueueSize()),
            () -> assertEquals(60, config.rateLimitRequestsPerMinute()),
            () -> assertEquals(120, config.rateLimitIpRequestsPerMinute()),
            () -> assertEquals(20, config.rateLimitBurst()),
            () -> assertEquals(10, config.wsHandshakeRatePerMinute()),
            () -> assertEquals(1, config.wsMaxConnectionsPerUser()),
            () -> assertEquals(300, config.wsIdleTimeoutSeconds()),
            () -> assertEquals(65536, config.wsMaxFrameBytes()),
            () -> assertEquals(262144, config.wsMaxMessageBytes()),
            () -> assertEquals("none", config.externalDeliveryProvider()),
            () -> assertEquals(5, config.externalDeliveryMaxAttempts()),
            () -> assertEquals(10000, config.externalDeliveryAttemptTimeoutMs()),
            () -> assertEquals(1000, config.externalDeliveryBackoffMs()),
            () -> assertEquals("Notifications", config.emailFromName())
        );
    }

    @Test
    void emptyEnvironmentUsesTheLocalDefaults() {
        AppConfig config = AppConfig.fromEnvironment(Map.of());

        assertAll(
            () -> assertEquals("local", config.appEnv()),
            () -> assertEquals("all", config.serviceRole()),
            () -> assertEquals("disabled", config.authMode()),
            () -> assertEquals("inmemory", config.deliveryTransport()),
            () -> assertEquals("", config.otelExporterOtlpEndpoint())
        );
    }

    @Test
    void aggregatesEveryMissingRequiredVariable() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-missing")));

        assertTrue(error.getMessage().startsWith("Invalid configuration for APP_ENV=production:"),
            error.getMessage());
        assertMentions(error, "POSTGRES_PASSWORD", "AUTH_MODE", "CORS_ALLOWED_ORIGINS",
            "OTEL_EXPORTER_OTLP_ENDPOINT");
    }

    @Test
    void treatsBlankValuesAsMissing() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-blank")));

        assertMentions(error, "POSTGRES_PASSWORD", "TEMPORAL_NAMESPACE", "AUTH_AUDIENCE",
            "PUBSUB_PROJECT_ID");
    }

    @Test
    void rejectsPlaceholdersInCloudWithoutEchoingTheirValues() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-placeholder")));

        assertMentions(error, "POSTGRES_USER", "POSTGRES_PASSWORD", "TEMPORAL_NAMESPACE",
            "AUTH_AUDIENCE", "PUBSUB_PROJECT_ID");
        for (String value : List.of("changeme", "password", "TODO", "<project-id>",
            "example-project")) {
            assertFalse(error.getMessage().contains(value),
                "The error must never echo the rejected value " + value);
        }
    }

    @Test
    void rejectsLocalhostAndNonHttpsCloudEndpoints() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-localhost")));

        assertMentions(error, "POSTGRES_URL", "TEMPORAL_ADDRESS", "AUTH_ISSUER",
            "OTEL_EXPORTER_OTLP_ENDPOINT");
    }

    @Test
    void rejectsDisabledAuthenticationOutsideLocal() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-auth-disabled")));

        assertMentions(error, "AUTH_MODE");
    }

    @Test
    void rejectsPlaintextTemporalOutsideLocal() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-plaintext-temporal")));

        assertMentions(error, "TEMPORAL_TLS_ENABLED");
    }

    @Test
    void rejectsWildcardCorsInCloud() {
        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(EnvFixtures.load("failure-wildcard-cors")));

        assertMentions(error, "CORS_ALLOWED_ORIGINS");
    }

    @Test
    void requiresReadableCertificateFilesWhenTlsIsEnabled() {
        Map<String, String> env = EnvFixtures.production();
        env.remove("POSTGRES_SSL_ROOT_CERT_PATH");
        env.remove("TEMPORAL_TLS_CERT_PATH");
        env.remove("TEMPORAL_TLS_KEY_PATH");
        env.remove("TEMPORAL_TLS_CA_PATH");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "POSTGRES_SSL_ROOT_CERT_PATH", "TEMPORAL_TLS_CERT_PATH",
            "TEMPORAL_TLS_KEY_PATH", "TEMPORAL_TLS_CA_PATH");
    }

    @Test
    void rejectsBadNumericBounds() {
        Map<String, String> env = EnvFixtures.production();
        env.put("HTTP_PORT", "0");
        env.put("DB_POOL_MIN_IDLE", "11");
        env.put("PUBSUB_MESSAGE_RETENTION_SECONDS", "599");
        env.put("OTEL_TRACES_SAMPLER_ARG", "1.5");
        env.put("WS_MAX_FRAME_BYTES", "-1");
        env.put("SHUTDOWN_GRACE_SECONDS", "0");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "HTTP_PORT", "DB_POOL_MIN_IDLE", "PUBSUB_MESSAGE_RETENTION_SECONDS",
            "OTEL_TRACES_SAMPLER_ARG", "WS_MAX_FRAME_BYTES", "SHUTDOWN_GRACE_SECONDS");
    }

    @Test
    void rejectsCredentialsEmbeddedInThePostgresUrlWithoutEchoingThem() {
        Map<String, String> env = EnvFixtures.production();
        env.put("POSTGRES_URL",
            "jdbc:postgresql://10.20.0.3:5432/notifications?sslmode=verify-full"
                + "&user=notifications&password=url-secret-value");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "POSTGRES_URL");
        assertFalse(error.getMessage().contains("url-secret-value"),
            "The error must never echo URL credentials");
    }

    @Test
    void rejectsCorsOriginsWithPathsOrTrailingSlashes() {
        Map<String, String> env = EnvFixtures.production();
        env.put("CORS_ALLOWED_ORIGINS", "https://app.notifications-prod.dev/");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "CORS_ALLOWED_ORIGINS");
    }

    @Test
    void rejectsUnknownAppEnv() {
        Map<String, String> env = EnvFixtures.production();
        env.put("APP_ENV", "qa");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertTrue(error.getMessage().contains("APP_ENV=qa"), error.getMessage());
    }

    @Test
    void resendProviderRequiresItsCredentials() {
        Map<String, String> env = EnvFixtures.production();
        env.put("EXTERNAL_DELIVERY_PROVIDER", "resend");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "RESEND_API_KEY", "EMAIL_FROM_ADDRESS");
        assertFalse(error.getMessage().contains("test-key"), "secrets are never echoed");
    }

    @Test
    void fcmProviderRequiresItsConfiguration() {
        Map<String, String> env = EnvFixtures.production();
        env.put("EXTERNAL_DELIVERY_PROVIDER", "fcm");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "FCM_PROJECT_ID", "FCM_VAPID_PUBLIC_KEY");
    }

    @Test
    void rejectsUnknownExternalDeliveryProvider() {
        Map<String, String> env = EnvFixtures.production();
        env.put("EXTERNAL_DELIVERY_PROVIDER", "both");

        ConfigurationException error = assertThrows(ConfigurationException.class,
            () -> AppConfig.fromEnvironment(env));

        assertMentions(error, "EXTERNAL_DELIVERY_PROVIDER");
    }

    private static void assertMentions(ConfigurationException error, String... variables) {
        assertFalse(error.errors().isEmpty(), "expected at least one validation error");
        for (String variable : variables) {
            assertTrue(error.errors().stream().anyMatch(message -> message.contains(variable)),
                "expected an error mentioning " + variable + " but got " + error.errors());
        }
    }
}
