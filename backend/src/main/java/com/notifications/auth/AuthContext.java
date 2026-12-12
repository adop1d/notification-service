package com.notifications.auth;

import java.time.Instant;

/** Verified caller identity derived from the token subject. */
public record AuthContext(String subject, String issuer, Instant expiresAt) {
}
