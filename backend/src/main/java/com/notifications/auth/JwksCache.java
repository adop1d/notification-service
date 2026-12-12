package com.notifications.auth;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Caches the provider JWKS and refreshes once when a token names an unknown
 * key id. Supports both the JWK-set and the Google x509-map response shapes.
 */
public final class JwksCache {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Supplier<JWKSet> loader;
    private final Duration ttl;
    private volatile JWKSet current;
    private volatile Instant loadedAt = Instant.EPOCH;

    JwksCache(Supplier<JWKSet> loader, Duration ttl) {
        this.loader = loader;
        this.ttl = ttl;
    }

    public static JwksCache remote(String url, Duration ttl) {
        HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        return new JwksCache(() -> fetch(client, url), ttl);
    }

    public JWK key(String keyId) {
        JWK key = get().getKeyByKeyId(keyId);
        if (key == null) {
            key = refresh().getKeyByKeyId(keyId);
        }
        return key;
    }

    public synchronized JWKSet get() {
        if (current == null || Instant.now().isAfter(loadedAt.plus(ttl))) {
            return refresh();
        }
        return current;
    }

    public synchronized JWKSet refresh() {
        current = loader.get();
        loadedAt = Instant.now();
        return current;
    }

    private static JWKSet fetch(HttpClient client, String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
            HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("JWKS endpoint returned " + response.statusCode());
            }
            return parse(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("JWKS fetch interrupted", e);
        } catch (Exception e) {
            throw new IllegalStateException("JWKS fetch failed: " + e.getMessage(), e);
        }
    }

    static JWKSet parse(String body) throws Exception {
        try {
            return JWKSet.parse(body);
        } catch (java.text.ParseException notJwkSet) {
            return fromX509Map(body);
        }
    }

    /** Google's robot endpoint returns {@code {"<kid>": "<PEM certificate>"}}. */
    private static JWKSet fromX509Map(String body) throws Exception {
        Map<String, String> certificates = MAPPER.readValue(body,
            new TypeReference<Map<String, String>>() { });
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        List<JWK> keys = new ArrayList<>();
        for (Map.Entry<String, String> entry : certificates.entrySet()) {
            byte[] der = Base64.getMimeDecoder().decode(
                entry.getValue()
                    .replace("-----BEGIN CERTIFICATE-----", "")
                    .replace("-----END CERTIFICATE-----", ""));
            X509Certificate certificate = (X509Certificate) factory.generateCertificate(
                new ByteArrayInputStream(der));
            keys.add(new RSAKey.Builder((RSAPublicKey) certificate.getPublicKey())
                .keyID(entry.getKey())
                .build());
        }
        return new JWKSet(keys);
    }
}
