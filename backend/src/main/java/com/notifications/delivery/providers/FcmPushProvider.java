package com.notifications.delivery.providers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.auth.oauth2.GoogleCredentials;
import com.notifications.delivery.ExternalDeliveryProvider;
import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import io.vertx.core.Future;
import io.vertx.core.Vertx;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * FCM HTTP v1 provider. Uses Application Default Credentials cached by
 * google-auth-library; a supplier seam keeps tests off the network.
 */
public class FcmPushProvider implements ExternalDeliveryProvider {

    static final String DEFAULT_ENDPOINT = "https://fcm.googleapis.com/v1/projects/%s/messages:send";
    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();
    private final String endpoint;
    private final String projectId;
    private final Supplier<String> bearerToken;
    private final Duration timeout;

    public FcmPushProvider(HttpClient http, String endpoint, String projectId,
                           Supplier<String> bearerToken, Duration timeout) {
        this.http = http;
        this.endpoint = endpoint;
        this.projectId = projectId;
        this.bearerToken = bearerToken;
        this.timeout = timeout;
    }

    @Override
    public String name() {
        return "fcm";
    }

    @Override
    public Future<ExternalDeliveryResult> send(ExternalDeliveryRequest request) {
        String token;
        try {
            token = bearerToken.get();
        } catch (RuntimeException e) {
            return Future.succeededFuture(ExternalDeliveryResult.permanentFailure(
                "provider_auth_failed", "provider authentication failed"));
        }
        if (token == null || token.isBlank()) {
            return Future.succeededFuture(ExternalDeliveryResult.permanentFailure(
                "provider_auth_failed", "provider authentication failed"));
        }
        HttpRequest httpRequest;
        try {
            httpRequest = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(timeout)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload(request)))
                .build();
        } catch (RuntimeException e) {
            return Future.succeededFuture(ExternalDeliveryResult.permanentFailure(
                "provider_rejected", "invalid request"));
        }
        return Future.fromCompletionStage(
            http.sendAsync(httpRequest, HttpResponse.BodyHandlers.ofString())
                .handle((response, error) -> {
                    if (error != null) {
                        return ExternalDeliveryResult.transientFailure("provider_unavailable",
                            "provider timeout");
                    }
                    return map(response.statusCode(), response.body());
                })
        );
    }

    private String payload(ExternalDeliveryRequest request) {
        ObjectNode root = mapper.createObjectNode();
        ObjectNode message = root.putObject("message");
        message.put("token", request.destination());
        ObjectNode notification = message.putObject("notification");
        notification.put("title", request.title());
        notification.put("body", request.body());
        message.putObject("data").put("notificationId", request.notificationId().toString());
        return root.toString();
    }

    ExternalDeliveryResult map(int status, String body) {
        if (status >= 200 && status < 300) {
            try {
                JsonNode json = mapper.readTree(body == null ? "{}" : body);
                return ExternalDeliveryResult.accepted(json.path("name").asText(null));
            } catch (Exception e) {
                return ExternalDeliveryResult.accepted(null);
            }
        }
        if (status == 429) {
            return ExternalDeliveryResult.transientFailure("provider_rate_limited",
                "provider rate limited");
        }
        String code = errorCode(body);
        if ("UNREGISTERED".equals(code) || "INVALID_ARGUMENT".equals(code)
            || "SENDER_ID_MISMATCH".equals(code)) {
            return ExternalDeliveryResult.permanentFailure("destination_invalid",
                "destination is no longer valid");
        }
        if ("UNAVAILABLE".equals(code) || "INTERNAL".equals(code)
            || "QUOTA_EXCEEDED".equals(code) || "RESOURCE_EXHAUSTED".equals(code)) {
            return ExternalDeliveryResult.transientFailure(
                "QUOTA_EXCEEDED".equals(code) || "RESOURCE_EXHAUSTED".equals(code)
                    ? "provider_rate_limited" : "provider_unavailable",
                "provider unavailable");
        }
        if ("UNAUTHENTICATED".equals(code) || "PERMISSION_DENIED".equals(code)) {
            return ExternalDeliveryResult.permanentFailure("provider_auth_failed",
                "provider authentication failed");
        }
        return status >= 500
            ? ExternalDeliveryResult.transientFailure("provider_unavailable",
                "provider unavailable")
            : ExternalDeliveryResult.permanentFailure("provider_rejected",
                "provider rejected the message");
    }

    private String errorCode(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        try {
            JsonNode error = mapper.readTree(body).path("error");
            JsonNode details = error.path("details");
            if (details.isArray()) {
                for (JsonNode detail : details) {
                    String errorCode = detail.path("errorCode").asText("");
                    if (!errorCode.isEmpty()) {
                        return errorCode;
                    }
                }
            }
            return error.path("status").asText("");
        } catch (Exception e) {
            return "";
        }
    }

    /** Lazy ADC supplier so a misconfigured worker fails per-send, not at boot. */
    public static Supplier<String> applicationDefaultCredentials(Vertx vertx) {
        GoogleCredentials[] cached = new GoogleCredentials[1];
        return () -> {
            try {
                if (cached[0] == null) {
                    cached[0] = GoogleCredentials.getApplicationDefault()
                        .createScoped(List.of(SCOPE));
                }
                cached[0].refreshIfExpired();
                var access = cached[0].getAccessToken();
                return access == null ? null : access.getTokenValue();
            } catch (Exception e) {
                throw new IllegalStateException("no application default credentials", e);
            }
        };
    }

    static String endpointFor(String projectId) {
        return String.format(DEFAULT_ENDPOINT, projectId);
    }
}
