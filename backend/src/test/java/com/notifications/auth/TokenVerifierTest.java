package com.notifications.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenVerifierTest {

    private static final String ISSUER = "https://securetoken.google.com/notifications-prod";
    private static final String AUDIENCE = "notifications-prod";

    private RSAKey signingKey;
    private TokenVerifier verifier;

    @BeforeEach
    void setUp() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("test-key").generate();
        JWKSet jwks = new JWKSet(signingKey.toPublicJWK());
        verifier = new TokenVerifier(ISSUER, AUDIENCE, jwks, Duration.ofSeconds(60));
    }

    @Test
    void acceptsValidTokenAndReturnsSubject() throws Exception {
        AuthContext context = verifier.verify(token("alice", ISSUER, AUDIENCE,
            Instant.now().minusSeconds(5), Instant.now().plusSeconds(600)));

        assertEquals("alice", context.subject());
    }

    @Test
    void rejectsWrongIssuer() throws Exception {
        AuthException error = assertThrows(AuthException.class, () -> verifier.verify(
            token("alice", "https://evil.example", AUDIENCE,
                Instant.now().minusSeconds(5), Instant.now().plusSeconds(600))));

        assertEquals(401, error.statusCode());
        assertTrue(error.getMessage().contains("issuer"));
    }

    @Test
    void rejectsWrongAudience() throws Exception {
        AuthException error = assertThrows(AuthException.class, () -> verifier.verify(
            token("alice", ISSUER, "another-project",
                Instant.now().minusSeconds(5), Instant.now().plusSeconds(600))));

        assertEquals(401, error.statusCode());
        assertTrue(error.getMessage().contains("audience"));
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        AuthException error = assertThrows(AuthException.class, () -> verifier.verify(
            token("alice", ISSUER, AUDIENCE,
                Instant.now().minusSeconds(1200), Instant.now().minusSeconds(120))));

        assertEquals(401, error.statusCode());
    }

    @Test
    void rejectsNotYetValidToken() throws Exception {
        AuthException error = assertThrows(AuthException.class, () -> verifier.verify(
            token("alice", ISSUER, AUDIENCE,
                Instant.now().plusSeconds(600), Instant.now().plusSeconds(1200))));

        assertEquals(401, error.statusCode());
    }

    @Test
    void acceptsSmallClockSkew() throws Exception {
        AuthContext context = verifier.verify(token("alice", ISSUER, AUDIENCE,
            Instant.now().minusSeconds(30), Instant.now().plusSeconds(600)));

        assertEquals("alice", context.subject());
    }

    @Test
    void rejectsMissingSubject() throws Exception {
        SignedJWT jwt = new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
            new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .build());
        jwt.sign(new RSASSASigner(signingKey));

        AuthException error = assertThrows(AuthException.class,
            () -> verifier.verify(jwt.serialize()));
        assertEquals(401, error.statusCode());
    }

    @Test
    void rejectsTokenSignedByAnotherKey() throws Exception {
        RSAKey other = new RSAKeyGenerator(2048).keyID("other").generate();
        SignedJWT jwt = new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
            validClaims("alice"));
        jwt.sign(new RSASSASigner(other));

        AuthException error = assertThrows(AuthException.class,
            () -> verifier.verify(jwt.serialize()));
        assertEquals(401, error.statusCode());
    }

    @Test
    void rejectsMalformedToken() {
        AuthException error = assertThrows(AuthException.class,
            () -> verifier.verify("not-a-jwt"));
        assertEquals(401, error.statusCode());
    }

    private String token(String subject, String issuer, String audience,
                         Instant issuedAt, Instant expiresAt) throws Exception {
        SignedJWT jwt = new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
            new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer(issuer)
                .audience(audience)
                .issueTime(Date.from(issuedAt))
                .notBeforeTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build());
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }

    private JWTClaimsSet validClaims(String subject) {
        return new JWTClaimsSet.Builder()
            .subject(subject)
            .issuer(ISSUER)
            .audience(List.of(AUDIENCE))
            .issueTime(Date.from(Instant.now().minusSeconds(5)))
            .notBeforeTime(Date.from(Instant.now().minusSeconds(5)))
            .expirationTime(Date.from(Instant.now().plusSeconds(600)))
            .build();
    }
}
