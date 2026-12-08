package com.notifications.temporal.activities;

import com.notifications.persistence.WebSocketPresenceRepository;

/**
 * Reads presence across replicas. Only the database row is authoritative; a
 * local socket map would miss a user connected to another API replica.
 */
public class CheckConnectionActivity implements CheckConnectionActivityIntf {

    private final WebSocketPresenceRepository presence;

    public CheckConnectionActivity(WebSocketPresenceRepository presence) {
        this.presence = presence;
    }

    public boolean checkConnection(String userId) {
        if (presence == null) {
            return false;
        }
        try {
            Boolean present = presence.isPresent(userId)
                .toCompletionStage().toCompletableFuture().join();
            return Boolean.TRUE.equals(present);
        } catch (Exception e) {
            return false;
        }
    }
}
