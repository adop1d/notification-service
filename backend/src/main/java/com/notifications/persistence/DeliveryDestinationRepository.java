package com.notifications.persistence;

import io.vertx.core.Future;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Destination registry for external channels. destination_value is protected:
 * callers receive the masked display_hint, except the delivery activity which
 * reads the active row directly to send.
 */
public class DeliveryDestinationRepository {

    private final DataSource dataSource;

    public DeliveryDestinationRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Future<Optional<DestinationRow>> findActive(String userId, String channel) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT id, user_id, channel, destination_value, display_hint, " +
                "status, consented_at FROM delivery_destinations " +
                "WHERE user_id = ? AND channel = ? AND status = 'active'";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, userId);
                ps.setString(2, channel);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(map(rs)) : Optional.empty();
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    public Future<DestinationRow> upsertEmailConsent(String userId, String email) {
        return upsert(userId, "email", email, maskEmail(email));
    }

    public Future<DestinationRow> upsertWebPushToken(String userId, String token) {
        return upsert(userId, "webpush", token, maskToken(token));
    }

    private Future<DestinationRow> upsert(String userId, String channel, String value,
                                          String displayHint) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            UUID id = UUID.randomUUID();
            try (Connection conn = dataSource.getConnection()) {
                conn.setAutoCommit(false);
                try {
                    revokeActive(conn, userId, channel);
                    String sql = "INSERT INTO delivery_destinations " +
                        "(id, user_id, channel, destination_value, display_hint, status, " +
                        "consented_at, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, 'active', now(), now(), now())";
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setObject(1, id);
                        ps.setString(2, userId);
                        ps.setString(3, channel);
                        ps.setString(4, value);
                        ps.setString(5, displayHint);
                        ps.executeUpdate();
                    }
                    conn.commit();
                    return new DestinationRow(id, userId, channel, value, displayHint,
                        "active", Instant.now());
                } catch (SQLException e) {
                    conn.rollback();
                    throw e;
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    public Future<Boolean> revoke(String userId, String channel) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            try (Connection conn = dataSource.getConnection()) {
                int revoked = revokeActive(conn, userId, channel);
                return revoked > 0;
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    public Future<Void> markInvalid(UUID id) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "UPDATE delivery_destinations SET status = 'invalid', " +
                "invalidated_at = now(), updated_at = now() " +
                "WHERE id = ? AND status = 'active'";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setObject(1, id);
                ps.executeUpdate();
                return null;
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    private static int revokeActive(Connection conn, String userId, String channel)
        throws SQLException {
        String sql = "UPDATE delivery_destinations SET status = 'revoked', " +
            "revoked_at = now(), updated_at = now() " +
            "WHERE user_id = ? AND channel = ? AND status = 'active'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, userId);
            ps.setString(2, channel);
            return ps.executeUpdate();
        }
    }

    private static DestinationRow map(ResultSet rs) throws SQLException {
        Timestamp consented = rs.getTimestamp("consented_at");
        return new DestinationRow(
            (UUID) rs.getObject("id"),
            rs.getString("user_id"),
            rs.getString("channel"),
            rs.getString("destination_value"),
            rs.getString("display_hint"),
            rs.getString("status"),
            consented == null ? null : consented.toInstant()
        );
    }

    static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return maskToken(email);
        }
        String local = email.substring(0, at);
        String domain = email.substring(at);
        return local.charAt(0) + "***" + domain;
    }

    static String maskToken(String token) {
        if (token == null || token.isBlank()) {
            return "";
        }
        String tail = token.length() <= 6 ? token : token.substring(token.length() - 6);
        return "***" + tail;
    }

    /** Full row for the delivery activity; never serialize this to responses. */
    public record DestinationRow(
        UUID id,
        String userId,
        String channel,
        String destinationValue,
        String displayHint,
        String status,
        Instant consentedAt
    ) {}

    /** Masked row safe for API responses and logs. */
    public record DeliveryDestination(
        UUID id,
        String channel,
        String displayHint,
        String status,
        Instant consentedAt
    ) {
        public static DeliveryDestination from(DestinationRow row) {
            return new DeliveryDestination(row.id(), row.channel(), row.displayHint(),
                row.status(), row.consentedAt());
        }
    }
}
