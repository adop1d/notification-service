package com.notifications.auth;

import java.time.Instant;

/**
 * Verified caller identity derived from the token subject. Email claims are
 * only populated when the token carries them; they are never logged.
 */
public record AuthContext(
    String subject,
    String issuer,
    Instant expiresAt,
    String email,
    Boolean emailVerified
) {
    public AuthContext(String subject, String issuer, Instant expiresAt) {
        this(subject, issuer, expiresAt, null, null);
    }
}
