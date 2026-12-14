package com.notifications.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.vertx.core.Future;

import com.google.auth.oauth2.GoogleCredentials;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Reads the user's current email from Identity Platform. The destination row is
 * only a consent record; the address actually used is looked up at send time,
 * so a changed or unverified identity fails closed instead of emailing an old
 * address.
 */
public class IdentityPlatformEmailResolver implements IdentityEmailResolver {

    private static final String ENDPOINT =
        "https://identitytoolkit.googleapis.com/v1/projects/%s/accounts:lookup";

    private final HttpClient http;
    private final ObjectMapper mapper = new ObjectMapper();
    private final String endpoint;
    private final Supplier<String> bearerToken;
    private final Duration timeout;

    public IdentityPlatformEmailResolver(HttpClient http, String projectId,
                                         Supplier<String> bearerToken, Duration timeout) {
        this.http = http;
        this.endpoint = String.format(ENDPOINT, projectId);
        this.bearerToken = bearerToken;
        this.timeout = timeout;
    }

    @Override
    public Future<Optional<String>> resolveVerifiedEmail(String userId) {        String token;
        try {
            token = bearerToken.get();
        } catch (RuntimeException e) {
            return Future.failedFuture(e);
        }
        ObjectNode body = mapper.createObjectNode();
        body.putArray("localId").add(userId);
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
            .timeout(timeout)
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();
        return Future.fromCompletionStage(
            http.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .handle((response, error) -> {
                    if (error != null) {
                        throw new RuntimeException("identity lookup failed", error);
                    }
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        throw new RuntimeException("identity lookup status " + response.statusCode());
                    }
                    try {
                        JsonNode users = mapper.readTree(response.body()).path("users");
                        if (!users.isArray() || users.isEmpty()) {
                            return Optional.<String>empty();
                        }
                        JsonNode user = users.get(0);
                        if (!user.path("emailVerified").asBoolean(false)) {
                            return Optional.<String>empty();
                        }
                        String email = user.path("email").asText("");
                        return email.isBlank() ? Optional.<String>empty() : Optional.of(email);
                    } catch (Exception e) {
                        throw new RuntimeException("identity lookup parse failed", e);
                    }
                })
        );
    }

    /** Lazy ADC supplier scoped for Identity Toolkit lookups. */
    public static Supplier<String> applicationDefaultCredentials() {
        GoogleCredentials[] cached = new GoogleCredentials[1];
        return () -> {
            try {
                if (cached[0] == null) {
                    cached[0] = GoogleCredentials.getApplicationDefault()
                        .createScoped(java.util.List.of(
                            "https://www.googleapis.com/auth/cloud-platform"));
                }
                cached[0].refreshIfExpired();
                var access = cached[0].getAccessToken();
                return access == null ? null : access.getTokenValue();
            } catch (Exception e) {
                throw new IllegalStateException("no application default credentials", e);
            }
        };
    }
}
