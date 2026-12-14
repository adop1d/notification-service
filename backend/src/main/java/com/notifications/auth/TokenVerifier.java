package com.notifications.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;

/**
 * Verifies Identity Platform ID tokens: RS256, issuer, audience, exp/iat/nbf
 * with a bounded clock skew, and a non-empty subject.
 */
public class TokenVerifier {

    private final String issuer;
    private final String audience;
    private final JwksCache jwks;
    private final Duration clockSkew;

    public TokenVerifier(String issuer, String audience, JWKSet jwks, Duration clockSkew) {
        this(issuer, audience, new JwksCache(() -> jwks, Duration.ofDays(3650)), clockSkew);
    }

    public TokenVerifier(String issuer, String audience, JwksCache jwks, Duration clockSkew) {
        this.issuer = issuer;
        this.audience = audience;
        this.jwks = jwks;
        this.clockSkew = clockSkew;
    }

    public AuthContext verify(String token) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm())) {
                throw unauthorized("invalid algorithm");
            }

            JWK key = jwks.key(jwt.getHeader().getKeyID());
            if (!(key instanceof RSAKey rsaKey) || rsaKey.toRSAPublicKey() == null) {
                throw unauthorized("unknown signing key");
            }
            if (!jwt.verify(new RSASSAVerifier(rsaKey.toRSAPublicKey()))) {
                throw unauthorized("invalid signature");
            }

            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Instant now = Instant.now();

            if (!issuer.equals(claims.getIssuer())) {
                throw unauthorized("invalid issuer");
            }
            List<String> audiences = claims.getAudience();
            if (audiences == null || !audiences.contains(audience)) {
                throw unauthorized("invalid audience");
            }

            Date expiration = claims.getExpirationTime();
            if (expiration == null || now.isAfter(expiration.toInstant().plus(clockSkew))) {
                throw unauthorized("token expired");
            }
            Date notBefore = claims.getNotBeforeTime();
            if (notBefore != null && now.isBefore(notBefore.toInstant().minus(clockSkew))) {
                throw unauthorized("token not yet valid");
            }
            Date issuedAt = claims.getIssueTime();
            if (issuedAt == null || issuedAt.toInstant().isAfter(now.plus(clockSkew))) {
                throw unauthorized("invalid issue time");
            }

            String subject = claims.getSubject();
            if (subject == null || subject.isBlank()) {
                throw unauthorized("missing subject");
            }
            String email = null;
            Boolean emailVerified = null;
            try {
                email = claims.getStringClaim("email");
                emailVerified = claims.getBooleanClaim("email_verified");
            } catch (Exception ignored) {
                // Claims are optional and are only trusted when well-formed.
            }
            return new AuthContext(subject, issuer, expiration.toInstant(), email, emailVerified);
        } catch (AuthException e) {
            throw e;
        } catch (Exception e) {
            throw unauthorized("malformed token");
        }
    }

    private static AuthException unauthorized(String reason) {
        return new AuthException(401, reason);
    }
}
