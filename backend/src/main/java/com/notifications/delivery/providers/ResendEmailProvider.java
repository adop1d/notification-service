package com.notifications.delivery.providers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.notifications.delivery.ExternalDeliveryProvider;
import com.notifications.delivery.ExternalDeliveryRequest;
import com.notifications.delivery.ExternalDeliveryResult;
import io.vertx.core.Future;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Resend email provider. The notification id is the stable Idempotency-Key, so
 * Temporal retries never send the same email twice within Resend's window.
 */
public class ResendEmailProvider implements ExternalDeliveryProvider {

    static final String DEFAULT_ENDPOINT = "https://api.resend.com/emails";

    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();
    private final String endpoint;
    private final String apiKey;
    private final String fromAddress;
    private final String fromName;
    private final String replyTo;
    private final Duration timeout;

    public ResendEmailProvider(HttpClient http, String endpoint, String apiKey,
                               String fromAddress, String fromName, String replyTo,
                               Duration timeout) {
        this.http = http;
        this.endpoint = endpoint;
        this.apiKey = apiKey;
        this.fromAddress = fromAddress;
        this.fromName = fromName;
        this.replyTo = replyTo;
        this.timeout = timeout;
    }

    @Override
    public String name() {
        return "resend";
    }

    @Override
    public Future<ExternalDeliveryResult> send(ExternalDeliveryRequest request) {
        HttpRequest httpRequest;
        try {
            httpRequest = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(timeout)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", request.notificationId().toString())
                .POST(HttpRequest.BodyPublishers.ofString(payload(request)))
                .build();
        } catch (RuntimeException e) {
            return Future.succeededFuture(
                ExternalDeliveryResult.permanentFailure("provider_rejected", "invalid request"));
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
        String from = fromName == null || fromName.isBlank()
            ? fromAddress
            : fromName + " <" + fromAddress + ">";
        root.put("from", from);
        ArrayNode to = root.putArray("to");
        to.add(request.destination());
        root.put("subject", request.title());
        root.put("text", request.body());
        root.put("html", toHtml(request.body()));
        if (replyTo != null && !replyTo.isBlank()) {
            root.put("reply_to", replyTo);
        }
        return root.toString();
    }

    static String toHtml(String text) {
        return escape(text).replace("\r\n", "\n").replace("\n", "<br>\n");
    }

    static String escape(String value) {
        Map<Character, String> entities = new LinkedHashMap<>();
        entities.put('&', "&amp;");
        entities.put('<', "&lt;");
        entities.put('>', "&gt;");
        entities.put('"', "&quot;");
        entities.put('\'', "&#39;");
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            String entity = entities.get(c);
            out.append(entity == null ? String.valueOf(c) : entity);
        }
        return out.toString();
    }

    ExternalDeliveryResult map(int status, String body) {
        if (status >= 200 && status < 300) {
            try {
                JsonNode json = mapper.readTree(body == null ? "{}" : body);
                String id = json.path("id").asText(null);
                return ExternalDeliveryResult.accepted(id);
            } catch (Exception e) {
                return ExternalDeliveryResult.accepted(null);
            }
        }
        // Never surface the provider body: it can contain the recipient address.
        return switch (status) {
            case 401, 403 -> ExternalDeliveryResult.permanentFailure(
                "provider_auth_failed", "provider authentication failed");
            case 429 -> ExternalDeliveryResult.transientFailure(
                "provider_rate_limited", "provider rate limited");
            case 400, 404, 422 -> ExternalDeliveryResult.permanentFailure(
                "provider_rejected", "provider rejected the message");
            default -> status >= 500
                ? ExternalDeliveryResult.transientFailure("provider_unavailable",
                    "provider unavailable")
                : ExternalDeliveryResult.permanentFailure("provider_rejected",
                    "provider rejected the message");
        };
    }
}
