package com.notifications.temporal.activities;

import com.notifications.persistence.WebSocketPresenceRepository;
import io.vertx.core.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheckConnectionActivityTest {

    @Test
    @DisplayName("Reads presence across replicas, not only the local session map")
    void returnsTrueWhenUserIsPresentGlobally() {
        StubPresence presence = new StubPresence(true);

        assertTrue(new CheckConnectionActivity(presence).checkConnection("user-1"));
    }

    @Test
    @DisplayName("Returns false when the user is not present globally")
    void returnsFalseWhenUserIsAbsent() {
        StubPresence presence = new StubPresence(false);

        assertFalse(new CheckConnectionActivity(presence).checkConnection("user-1"));
    }

    @Test
    @DisplayName("Returns false when no presence repository is available")
    void returnsFalseWithoutRepository() {
        assertFalse(new CheckConnectionActivity(null).checkConnection("user-1"));
    }

    private static final class StubPresence extends WebSocketPresenceRepository {
        private final boolean present;

        StubPresence(boolean present) {
            super(null);
            this.present = present;
        }

        @Override
        public Future<Boolean> isPresent(String userId) {
            return Future.succeededFuture(present);
        }
    }
}
