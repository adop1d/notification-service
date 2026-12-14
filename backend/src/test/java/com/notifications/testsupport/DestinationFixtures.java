package com.notifications.testsupport;

import com.notifications.persistence.DeliveryDestinationRepository.DestinationRow;

import java.time.Instant;
import java.util.UUID;

/** Builders for active and revoked destination rows used by delivery tests. */
public final class DestinationFixtures {

    private DestinationFixtures() {
    }

    public static DestinationRow emailRow(String userId, String email) {
        return new DestinationRow(UUID.randomUUID(), userId, "email", email,
            mask(email), "active", Instant.now());
    }

    public static DestinationRow revokedEmailRow(String userId, String email) {
        return new DestinationRow(UUID.randomUUID(), userId, "email", email,
            mask(email), "revoked", Instant.now());
    }

    private static String mask(String email) {
        int at = email.indexOf('@');
        return at <= 0 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
