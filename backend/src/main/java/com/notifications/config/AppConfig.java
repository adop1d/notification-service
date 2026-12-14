package com.notifications.config;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Validated startup configuration from contracts/configuration.md. The
 * environment is read exactly once; every failure is reported together before
 * the caller opens a listener or connects to Temporal.
 */
public record AppConfig(
    String appEnv,
    String serviceRole,
    int httpPort,
    String logLevel,
    int shutdownGraceSeconds,
    String postgresUrl,
    String postgresUser,
    String postgresPassword,
    String postgresSslRootCertPath,
    int dbPoolMaxSize,
    int dbPoolMinIdle,
    String temporalAddress,
    String temporalNamespace,
    boolean temporalTlsEnabled,
    String temporalTlsCertPath,
    String temporalTlsKeyPath,
    String temporalTlsCaPath,
    long retryInitialBackoffMs,
    int workerMaxConcurrentActivities,
    int workerMaxConcurrentWorkflowTasks,
    String authMode,
    String authIssuer,
    String authAudience,
    String authJwksUrl,
    List<String> corsAllowedOrigins,
    String deliveryTransport,
    String pubsubProjectId,
    String pubsubTopic,
    String pubsubSubscriptionPrefix,
    int pubsubAckDeadlineSeconds,
    int pubsubMessageRetentionSeconds,
    long pubsubSubscriptionTtlSeconds,
    String otelExporterOtlpEndpoint,
    String otelServiceName,
    String otelServiceVersion,
    String otelTracesSampler,
    long otelExporterOtlpTimeoutMs,
    int otelBspMaxQueueSize,
    int rateLimitRequestsPerMinute,
    int rateLimitIpRequestsPerMinute,
    int rateLimitBurst,
    int wsHandshakeRatePerMinute,
    int wsMaxConnectionsPerUser,
    int wsIdleTimeoutSeconds,
    long wsMaxFrameBytes,
    long wsMaxMessageBytes,
    String externalDeliveryProvider,
    int externalDeliveryMaxAttempts,
    int externalDeliveryAttemptTimeoutMs,
    int externalDeliveryBackoffMs,
    String resendApiKey,
    String emailFromAddress,
    String emailFromName,
    String emailReplyTo,
    String fcmProjectId,
    String fcmVapidPublicKey
) {

    public static AppConfig fromEnvironment(Map<String, String> source) {
        Map<String, String> env = new LinkedHashMap<>();
        if (source != null) {
            source.forEach((key, value) -> env.put(key, value == null ? "" : value.trim()));
        }

        String appEnv = value(env, "APP_ENV", "local");
        boolean local = "local".equals(appEnv);
        boolean cloud = "staging".equals(appEnv) || "production".equals(appEnv);
        Errors errors = new Errors();
        if (!local && !cloud) {
            errors.add("APP_ENV must be local, staging, or production (got APP_ENV=" + appEnv + ")");
        }

        String serviceRole = resolve(errors, env, "SERVICE_ROLE", "all", local, cloud);
        requireEnum(errors, "SERVICE_ROLE", serviceRole, List.of("all", "api", "worker"));
        if (cloud && "all".equals(serviceRole)) {
            errors.add("SERVICE_ROLE must be api or worker when APP_ENV is staging or production");
        }

        String httpPortValue = env.get("HTTP_PORT");
        int httpPort;
        if (httpPortValue == null || httpPortValue.isBlank()) {
            String portValue = env.get("PORT");
            if (portValue == null || portValue.isBlank()) {
                if (cloud) {
                    errors.add("HTTP_PORT is required when APP_ENV is " + appEnv);
                }
                httpPort = 8080;
            } else {
                httpPort = integer(errors, env, "PORT", 8080, 1, 65535, true, cloud);
            }
        } else {
            httpPort = integer(errors, env, "HTTP_PORT", 8080, 1, 65535, true, cloud);
        }
        String logLevel = value(env, "LOG_LEVEL", "info");
        requireEnum(errors, "LOG_LEVEL", logLevel, List.of("debug", "info", "warn", "error"));
        int shutdownGraceSeconds = integer(errors, env, "SHUTDOWN_GRACE_SECONDS", 30, 1,
            Integer.MAX_VALUE, false, cloud);

        String postgresUrl = resolve(errors, env, "POSTGRES_URL",
            "jdbc:postgresql://localhost:5432/notifications?sslmode=disable", local, cloud);
        String postgresUser = resolve(errors, env, "POSTGRES_USER", "notifications", local, cloud);
        String postgresPassword = resolve(errors, env, "POSTGRES_PASSWORD", "notifications",
            local, cloud);
        String postgresSslRootCertPath = value(env, "POSTGRES_SSL_ROOT_CERT_PATH", "");

        validatePostgresUrl(errors, postgresUrl, cloud);
        if (cloud) {
            rejectPlaceholder(errors, "POSTGRES_USER", postgresUser);
            rejectPlaceholder(errors, "POSTGRES_PASSWORD", postgresPassword);
        }
        boolean verifyFull = postgresUrl.toLowerCase(Locale.ROOT).contains("sslmode=verify-full");
        if (verifyFull && postgresSslRootCertPath.isEmpty()) {
            errors.add("POSTGRES_SSL_ROOT_CERT_PATH is required when POSTGRES_URL uses "
                + "sslmode=verify-full");
        }
        requireReadable(errors, "POSTGRES_SSL_ROOT_CERT_PATH", postgresSslRootCertPath);

        int dbPoolMaxSize = integer(errors, env, "DB_POOL_MAX_SIZE", 10, 1,
            Integer.MAX_VALUE, false, cloud);
        int dbPoolMinIdle = integer(errors, env, "DB_POOL_MIN_IDLE", 2, 0,
            Integer.MAX_VALUE, false, cloud);
        if (dbPoolMinIdle > dbPoolMaxSize) {
            errors.add("DB_POOL_MIN_IDLE must not exceed DB_POOL_MAX_SIZE");
        }

        String temporalAddress = resolve(errors, env, "TEMPORAL_ADDRESS", "localhost:7233",
            local, cloud);
        validateHostPort(errors, "TEMPORAL_ADDRESS", temporalAddress);
        if (cloud && isLocalHost(temporalAddress)) {
            errors.add("TEMPORAL_ADDRESS must not point to localhost when APP_ENV is staging or "
                + "production");
        }
        String temporalNamespace = resolve(errors, env, "TEMPORAL_NAMESPACE", "default", local,
            cloud);
        if (cloud) {
            rejectPlaceholder(errors, "TEMPORAL_NAMESPACE", temporalNamespace);
        }

        String rawTls = value(env, "TEMPORAL_TLS_ENABLED", local ? "false" : "");
        if (rawTls.isEmpty()) {
            if (cloud) {
                errors.add("TEMPORAL_TLS_ENABLED is required when APP_ENV is staging or production");
            }
        } else if (!"true".equalsIgnoreCase(rawTls) && !"false".equalsIgnoreCase(rawTls)) {
            errors.add("TEMPORAL_TLS_ENABLED must be true or false");
        }
        boolean temporalTlsEnabled = "true".equalsIgnoreCase(rawTls);
        if (cloud && !temporalTlsEnabled) {
            errors.add("TEMPORAL_TLS_ENABLED must be true when APP_ENV is staging or production");
        }
        String temporalTlsCertPath = value(env, "TEMPORAL_TLS_CERT_PATH", "");
        String temporalTlsKeyPath = value(env, "TEMPORAL_TLS_KEY_PATH", "");
        String temporalTlsCaPath = value(env, "TEMPORAL_TLS_CA_PATH", "");
        if (temporalTlsEnabled) {
            requirePresent(errors, "TEMPORAL_TLS_CERT_PATH", temporalTlsCertPath);
            requirePresent(errors, "TEMPORAL_TLS_KEY_PATH", temporalTlsKeyPath);
            requirePresent(errors, "TEMPORAL_TLS_CA_PATH", temporalTlsCaPath);
            requireReadable(errors, "TEMPORAL_TLS_CERT_PATH", temporalTlsCertPath);
            requireReadable(errors, "TEMPORAL_TLS_KEY_PATH", temporalTlsKeyPath);
            requireReadable(errors, "TEMPORAL_TLS_CA_PATH", temporalTlsCaPath);
        }
        long retryInitialBackoffMs = integer(errors, env, "RETRY_INITIAL_BACKOFF_MS", 1000, 1,
            Integer.MAX_VALUE, false, cloud);
        int workerMaxConcurrentActivities = integer(errors, env,
            "WORKER_MAX_CONCURRENT_ACTIVITIES", 20, 1, Integer.MAX_VALUE, false, cloud);
        int workerMaxConcurrentWorkflowTasks = integer(errors, env,
            "WORKER_MAX_CONCURRENT_WORKFLOW_TASKS", 10, 1, Integer.MAX_VALUE, false, cloud);

        String authMode = resolve(errors, env, "AUTH_MODE", "disabled", local, cloud);
        requireEnum(errors, "AUTH_MODE", authMode, List.of("disabled", "identity-platform"));
        if (cloud && "disabled".equals(authMode)) {
            errors.add("AUTH_MODE must be identity-platform when APP_ENV is staging or production");
        }
        String authIssuer = resolve(errors, env, "AUTH_ISSUER", "", local, cloud);
        String authAudience = resolve(errors, env, "AUTH_AUDIENCE", "", local, cloud);
        String authJwksUrl = resolve(errors, env, "AUTH_JWKS_URL", "", local, cloud);
        validateHttpsUrl(errors, "AUTH_ISSUER", authIssuer, cloud);
        validateHttpsUrl(errors, "AUTH_JWKS_URL", authJwksUrl, cloud);
        if (cloud) {
            rejectPlaceholder(errors, "AUTH_AUDIENCE", authAudience);
        }

        String rawCors = resolve(errors, env, "CORS_ALLOWED_ORIGINS",
            "http://localhost:5173,http://localhost:3000", local, cloud);
        List<String> corsAllowedOrigins = validateCors(errors, rawCors, cloud);

        String deliveryTransport = resolve(errors, env, "DELIVERY_TRANSPORT", "inmemory", local,
            cloud);
        requireEnum(errors, "DELIVERY_TRANSPORT", deliveryTransport, List.of("inmemory", "pubsub"));
        if (cloud && "inmemory".equals(deliveryTransport)) {
            errors.add("DELIVERY_TRANSPORT must be pubsub when APP_ENV is staging or production");
        }
        boolean pubsub = "pubsub".equals(deliveryTransport);
        String pubsubProjectId = value(env, "PUBSUB_PROJECT_ID", "");
        if (pubsub) {
            requirePresent(errors, "PUBSUB_PROJECT_ID", pubsubProjectId);
            if (cloud) {
                rejectPlaceholder(errors, "PUBSUB_PROJECT_ID", pubsubProjectId);
            }
        }
        String pubsubTopic = value(env, "PUBSUB_TOPIC", "notification-delivery");
        requirePresent(errors, "PUBSUB_TOPIC", pubsubTopic);
        String pubsubSubscriptionPrefix = value(env, "PUBSUB_SUBSCRIPTION_PREFIX", "ws-delivery");
        requirePresent(errors, "PUBSUB_SUBSCRIPTION_PREFIX", pubsubSubscriptionPrefix);
        int pubsubAckDeadlineSeconds = integer(errors, env, "PUBSUB_ACK_DEADLINE_SECONDS", 30, 1,
            Integer.MAX_VALUE, false, cloud);
        int pubsubMessageRetentionSeconds = integer(errors, env,
            "PUBSUB_MESSAGE_RETENTION_SECONDS", 600, 600, Integer.MAX_VALUE, false, cloud);
        long pubsubSubscriptionTtlSeconds = integer(errors, env,
            "PUBSUB_SUBSCRIPTION_TTL_SECONDS", 86400, 1, Integer.MAX_VALUE, false, cloud);

        String otelExporterOtlpEndpoint = resolve(errors, env, "OTEL_EXPORTER_OTLP_ENDPOINT", "",
            local, cloud);
        validateOtelEndpoint(errors, otelExporterOtlpEndpoint, cloud);
        String otelServiceName = value(env, "OTEL_SERVICE_NAME", "notification-backend");
        requirePresent(errors, "OTEL_SERVICE_NAME", otelServiceName);
        String otelServiceVersion = value(env, "OTEL_SERVICE_VERSION", "dev");
        requirePresent(errors, "OTEL_SERVICE_VERSION", otelServiceVersion);
        String otelTracesSampler = value(env, "OTEL_TRACES_SAMPLER",
            "parentbased_always_on");
        requireEnum(errors, "OTEL_TRACES_SAMPLER", otelTracesSampler, List.of(
            "parentbased_always_on", "parentbased_always_off", "parentbased_traceidratio",
            "always_on", "always_off", "traceidratio"));
        String samplerArg = value(env, "OTEL_TRACES_SAMPLER_ARG", "");
        if (!samplerArg.isEmpty()) {
            try {
                double ratio = Double.parseDouble(samplerArg);
                if (ratio < 0.0 || ratio > 1.0) {
                    errors.add("OTEL_TRACES_SAMPLER_ARG must be between 0.0 and 1.0");
                }
            } catch (NumberFormatException e) {
                errors.add("OTEL_TRACES_SAMPLER_ARG must be a number between 0.0 and 1.0");
            }
        }
        long otelExporterOtlpTimeoutMs = integer(errors, env, "OTEL_EXPORTER_OTLP_TIMEOUT_MS",
            3000, 1, Integer.MAX_VALUE, false, cloud);
        int otelBspMaxQueueSize = integer(errors, env, "OTEL_BSP_MAX_QUEUE_SIZE", 2048, 1,
            Integer.MAX_VALUE, false, cloud);

        int rateLimitRequestsPerMinute = integer(errors, env, "RATE_LIMIT_REQUESTS_PER_MINUTE",
            60, 1, Integer.MAX_VALUE, false, cloud);
        int rateLimitIpRequestsPerMinute = integer(errors, env,
            "RATE_LIMIT_IP_REQUESTS_PER_MINUTE", 120, 1, Integer.MAX_VALUE, false, cloud);
        int rateLimitBurst = integer(errors, env, "RATE_LIMIT_BURST", 20, 1,
            Integer.MAX_VALUE, false, cloud);
        int wsHandshakeRatePerMinute = integer(errors, env, "WS_HANDSHAKE_RATE_PER_MINUTE", 10, 1,
            Integer.MAX_VALUE, false, cloud);
        int wsMaxConnectionsPerUser = integer(errors, env, "WS_MAX_CONNECTIONS_PER_USER", 1, 1,
            Integer.MAX_VALUE, false, cloud);
        int wsIdleTimeoutSeconds = integer(errors, env, "WS_IDLE_TIMEOUT_SECONDS", 300, 1,
            Integer.MAX_VALUE, false, cloud);
        long wsMaxFrameBytes = integer(errors, env, "WS_MAX_FRAME_BYTES", 65536, 1,
            Integer.MAX_VALUE, false, cloud);
        long wsMaxMessageBytes = integer(errors, env, "WS_MAX_MESSAGE_BYTES", 262144, 1,
            Integer.MAX_VALUE, false, cloud);

        // 006: exactly one external provider. Local defaults to none (release-first);
        // cloud must state it explicitly so a forgotten value never silently delivers.
        String externalDeliveryProvider = resolve(errors, env, "EXTERNAL_DELIVERY_PROVIDER",
            "none", local, cloud);
        requireEnum(errors, "EXTERNAL_DELIVERY_PROVIDER", externalDeliveryProvider,
            List.of("none", "resend", "fcm"));
        int externalDeliveryMaxAttempts = integer(errors, env,
            "EXTERNAL_DELIVERY_MAX_ATTEMPTS", 5, 1, 10, false, cloud);
        int externalDeliveryAttemptTimeoutMs = integer(errors, env,
            "EXTERNAL_DELIVERY_ATTEMPT_TIMEOUT_MS", 10000, 1000, 30000, false, cloud);
        int externalDeliveryBackoffMs = integer(errors, env,
            "EXTERNAL_DELIVERY_BACKOFF_MS", 1000, 100, 60000, false, cloud);
        String resendApiKey = value(env, "RESEND_API_KEY", "");
        String emailFromAddress = value(env, "EMAIL_FROM_ADDRESS", "");
        String emailFromName = value(env, "EMAIL_FROM_NAME", "Notifications");
        String emailReplyTo = value(env, "EMAIL_REPLY_TO", "");
        String fcmProjectId = value(env, "FCM_PROJECT_ID", "");
        String fcmVapidPublicKey = value(env, "FCM_VAPID_PUBLIC_KEY", "");
        if ("resend".equals(externalDeliveryProvider)) {
            requirePresent(errors, "RESEND_API_KEY", resendApiKey);
            requirePresent(errors, "EMAIL_FROM_ADDRESS", emailFromAddress);
            if (cloud) {
                rejectPlaceholder(errors, "RESEND_API_KEY", resendApiKey);
                rejectPlaceholder(errors, "EMAIL_FROM_ADDRESS", emailFromAddress);
                if (isLocalHost(emailFromAddress)) {
                    errors.add("EMAIL_FROM_ADDRESS must not point to localhost");
                }
            }
        } else if ("fcm".equals(externalDeliveryProvider)) {
            requirePresent(errors, "FCM_PROJECT_ID", fcmProjectId);
            requirePresent(errors, "FCM_VAPID_PUBLIC_KEY", fcmVapidPublicKey);
            if (cloud) {
                rejectPlaceholder(errors, "FCM_PROJECT_ID", fcmProjectId);
            }
        }

        if (!errors.messages.isEmpty()) {
            throw new ConfigurationException(appEnv, errors.messages);
        }
        return new AppConfig(appEnv, serviceRole, httpPort, logLevel, shutdownGraceSeconds,
            postgresUrl, postgresUser, postgresPassword, postgresSslRootCertPath,
            dbPoolMaxSize, dbPoolMinIdle, temporalAddress, temporalNamespace,
            temporalTlsEnabled, temporalTlsCertPath, temporalTlsKeyPath, temporalTlsCaPath,
            retryInitialBackoffMs, workerMaxConcurrentActivities,
            workerMaxConcurrentWorkflowTasks, authMode, authIssuer, authAudience, authJwksUrl,
            List.copyOf(corsAllowedOrigins), deliveryTransport, pubsubProjectId, pubsubTopic,
            pubsubSubscriptionPrefix, pubsubAckDeadlineSeconds, pubsubMessageRetentionSeconds,
            pubsubSubscriptionTtlSeconds, otelExporterOtlpEndpoint, otelServiceName,
            otelServiceVersion, otelTracesSampler, otelExporterOtlpTimeoutMs,
            otelBspMaxQueueSize, rateLimitRequestsPerMinute, rateLimitIpRequestsPerMinute,
            rateLimitBurst, wsHandshakeRatePerMinute, wsMaxConnectionsPerUser,
            wsIdleTimeoutSeconds, wsMaxFrameBytes, wsMaxMessageBytes,
            externalDeliveryProvider, externalDeliveryMaxAttempts,
            externalDeliveryAttemptTimeoutMs, externalDeliveryBackoffMs, resendApiKey,
            emailFromAddress, emailFromName, emailReplyTo, fcmProjectId, fcmVapidPublicKey);
    }

    private static String resolve(Errors errors, Map<String, String> env, String key,
                                  String localDefault, boolean local, boolean cloud) {
        String raw = value(env, key, "");
        if (!raw.isEmpty()) {
            return raw;
        }
        if (cloud) {
            errors.add(key + " is required when APP_ENV is staging or production");
            return "";
        }
        return local ? localDefault : "";
    }

    private static int integer(Errors errors, Map<String, String> env, String key, int fallback,
                               int min, int max, boolean requiredInCloud, boolean cloud) {
        String raw = value(env, key, "");
        if (raw.isEmpty()) {
            if (requiredInCloud && cloud) {
                errors.add(key + " is required when APP_ENV is staging or production");
            }
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw);
            if (parsed < min || parsed > max) {
                errors.add(key + " must be between " + min + " and " + max);
            }
            return parsed;
        } catch (NumberFormatException e) {
            errors.add(key + " must be an integer between " + min + " and " + max);
            return fallback;
        }
    }

    private static String value(Map<String, String> env, String key, String fallback) {
        String raw = env.get(key);
        return raw == null || raw.isBlank() ? fallback : raw;
    }

    private static void requirePresent(Errors errors, String key, String value) {
        if (value == null || value.isBlank()) {
            errors.add(key + " is required");
        }
    }

    private static void requireEnum(Errors errors, String key, String value,
                                    List<String> allowed) {
        if (!value.isEmpty() && !allowed.contains(value)) {
            errors.add(key + " must be one of " + String.join(", ", allowed));
        }
    }

    private static void rejectPlaceholder(Errors errors, String key, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("changeme") || lower.contains("password") || lower.contains("localhost")
            || lower.contains("example") || lower.contains("todo") || lower.contains("<")
            || lower.contains(">")) {
            errors.add(key + " must not contain a placeholder or local-only value");
        }
    }

    private static void requireReadable(Errors errors, String key, String path) {
        if (path.isBlank()) {
            return;
        }
        try {
            if (!Files.isReadable(Path.of(path))) {
                errors.add(key + " must point to a readable file");
            }
        } catch (RuntimeException e) {
            errors.add(key + " must point to a readable file");
        }
    }

    private static void validatePostgresUrl(Errors errors, String url, boolean cloud) {
        if (url.isEmpty()) {
            return;
        }
        if (!url.startsWith("jdbc:postgresql://")) {
            errors.add("POSTGRES_URL must start with jdbc:postgresql://");
            return;
        }
        if (url.matches(".*//[^/]*@.*") || url.matches("(?i).*[?&](user|password)=.*")) {
            errors.add("POSTGRES_URL must not embed credentials");
        }
        if (cloud && !url.toLowerCase(Locale.ROOT).contains("sslmode=verify-full")) {
            errors.add("POSTGRES_URL must use sslmode=verify-full when APP_ENV is staging or "
                + "production");
        }
        if (cloud && isLocalHost(url)) {
            errors.add("POSTGRES_URL must not point to localhost when APP_ENV is staging or "
                + "production");
        }
    }

    private static void validateHostPort(Errors errors, String key, String value) {
        if (value.isEmpty()) {
            return;
        }
        int colon = value.lastIndexOf(':');
        if (colon <= 0 || colon == value.length() - 1) {
            errors.add(key + " must be host:port");
            return;
        }
        try {
            int port = Integer.parseInt(value.substring(colon + 1));
            if (port < 1 || port > 65535) {
                errors.add(key + " must contain a port between 1 and 65535");
            }
        } catch (NumberFormatException e) {
            errors.add(key + " must contain a numeric port");
        }
    }

    private static void validateHttpsUrl(Errors errors, String key, String value, boolean cloud) {
        if (value.isEmpty()) {
            return;
        }
        try {
            URI uri = URI.create(value);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null) {
                errors.add(key + " must be an https URL");
            } else if (cloud && isLocalHost(value)) {
                errors.add(key + " must not point to localhost when APP_ENV is staging or "
                    + "production");
            }
        } catch (IllegalArgumentException e) {
            errors.add(key + " must be an https URL");
        }
    }

    private static void validateOtelEndpoint(Errors errors, String value, boolean cloud) {
        if (value.isEmpty()) {
            return;
        }
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (uri.getHost() == null || (!"http".equals(scheme) && !"https".equals(scheme))) {
                errors.add("OTEL_EXPORTER_OTLP_ENDPOINT must be an http(s) URL");
            } else if (cloud && isLocalHost(value)) {
                errors.add("OTEL_EXPORTER_OTLP_ENDPOINT must not point to localhost when APP_ENV "
                    + "is staging or production");
            }
        } catch (IllegalArgumentException e) {
            errors.add("OTEL_EXPORTER_OTLP_ENDPOINT must be an http(s) URL");
        }
    }

    private static List<String> validateCors(Errors errors, String raw, boolean cloud) {
        if (raw.isEmpty()) {
            return List.of();
        }
        List<String> origins = new ArrayList<>();
        for (String origin : raw.split(",")) {
            String trimmed = origin.trim();
            if (trimmed.isEmpty() || "*".equals(trimmed)) {
                errors.add("CORS_ALLOWED_ORIGINS must contain absolute origins without *");
                continue;
            }
            try {
                URI uri = URI.create(trimmed);
                boolean absolute = uri.getScheme() != null && uri.getHost() != null
                    && uri.getRawUserInfo() == null
                    && (uri.getPath() == null || uri.getPath().isEmpty())
                    && uri.getQuery() == null && uri.getFragment() == null;
                boolean exactOrigin = absolute
                    && trimmed.equals(uri.getScheme() + "://" + uri.getRawAuthority());
                if (!exactOrigin || (cloud && !"https".equals(uri.getScheme()))) {
                    errors.add("CORS_ALLOWED_ORIGINS must contain only absolute "
                        + (cloud ? "https " : "") + "origins without paths or trailing slashes");
                    continue;
                }
                origins.add(trimmed);
            } catch (IllegalArgumentException e) {
                errors.add("CORS_ALLOWED_ORIGINS must contain only absolute origins");
            }
        }
        if (cloud && origins.isEmpty()) {
            errors.add("CORS_ALLOWED_ORIGINS must contain at least one https origin");
        }
        return origins;
    }

    private static boolean isLocalHost(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("localhost") || lower.contains("127.0.0.1")
            || lower.contains("0.0.0.0");
    }

    private static final class Errors {
        private final List<String> messages = new ArrayList<>();

        private void add(String message) {
            messages.add(message);
        }
    }
}
