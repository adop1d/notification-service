package com.notifications.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import javax.sql.DataSource;

import io.vertx.core.Future;

/**
 * PostgreSQL-backed repository for the notifications table per data-model.md.
 * All methods are non-blocking: JDBC calls run on Vert.x worker thread pool
 * and results are returned as Vert.x Futures.
 *
 * Delivery and cancellation take a row lock before changing status so the
 * outcome is decided by whichever transaction acquires the lock first.
 */
public class NotificationRepository {

    private static final String COLUMNS =
        "id, user_id, title, body, scheduled_at, status, channel, " +
        "attempts, max_attempts, created_at, delivered_at, error_message, " +
        "temporal_workflow_id, error_code, provider_message_id";

    private final DataSource dataSource;

    public NotificationRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Insert a new notification with status 'scheduled'.
     * Returns false when the (user_id, idempotency_key) partial unique index
     * already holds a row, so the caller can return the existing notification.
     */
    public Future<Boolean> insert(UUID id, String userId, String title, String body,
                                  Instant scheduledAt, String channel,
                                  String temporalWorkflowId, String idempotencyKey) {
        return insert(id, userId, title, body, scheduledAt, channel, 12,
            temporalWorkflowId, idempotencyKey);
    }

    /** Insert with an explicit attempt budget (external channels use their own). */
    public Future<Boolean> insert(UUID id, String userId, String title, String body,
                                  Instant scheduledAt, String channel, int maxAttempts,
                                  String temporalWorkflowId, String idempotencyKey) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "INSERT INTO notifications " +
                    "(id, user_id, title, body, scheduled_at, status, channel, " +
                    "attempts, max_attempts, created_at, temporal_workflow_id, idempotency_key) " +
                    "VALUES (?, ?, ?, ?, ?, 'scheduled', ?, 0, ?, now(), ?, ?)";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setObject(1, id);
                    ps.setString(2, userId);
                    ps.setString(3, title);
                    ps.setString(4, body);
                    ps.setTimestamp(5, Timestamp.from(scheduledAt));
                    ps.setString(6, channel);
                    ps.setInt(7, maxAttempts);
                    ps.setString(8, temporalWorkflowId);
                    ps.setString(9, idempotencyKey);
                    ps.executeUpdate();
                    return true;
                } catch (SQLException e) {
                    if ("23505".equals(e.getSQLState())) {
                        return false;
                    }
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Find a notification by id regardless of status.
     */
    public Future<Optional<NotificationRow>> findById(UUID id) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "SELECT " + COLUMNS + " FROM notifications WHERE id = ?";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setObject(1, id);
                    try (ResultSet rs = ps.executeQuery()) {
                        return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Find a notification only when it belongs to the requesting user.
     */
    public Future<Optional<NotificationRow>> findByIdAndUserId(UUID id, String userId) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "SELECT " + COLUMNS + " FROM notifications " +
                    "WHERE id = ? AND user_id = ?";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setObject(1, id);
                    ps.setString(2, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Find the notification for a (user_id, idempotency_key) pair.
     */
    public Future<Optional<NotificationRow>> findByUserIdAndIdempotencyKey(String userId,
                                                                          String idempotencyKey) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "SELECT " + COLUMNS + " FROM notifications " +
                    "WHERE user_id = ? AND idempotency_key = ?";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, userId);
                    ps.setString(2, idempotencyKey);
                    try (ResultSet rs = ps.executeQuery()) {
                        return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Find notifications by user id and optional status filter.
     * Uses the (user_id, status) index.
     */
    public Future<List<NotificationRow>> findByUserIdAndStatus(String userId, String status) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                List<NotificationRow> rows = new ArrayList<>();
                String sql = "SELECT " + COLUMNS + " FROM notifications WHERE user_id = ?";
                List<Object> params = new ArrayList<>();
                params.add(userId);
                if (status != null && !status.isBlank()) {
                    sql += " AND status = ?";
                    params.add(status);
                }
                sql += " ORDER BY scheduled_at ASC";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    for (int i = 0; i < params.size(); i++) {
                        ps.setObject(i + 1, params.get(i));
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            rows.add(mapRow(rs));
                        }
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
                return rows;
            })
        );
    }

    /**
     * Find notifications still eligible for delivery for a user:
     * status IN ('scheduled', 'sending', 'failed'). Used on reconnect to
     * signal their workflows.
     */
    public Future<List<NotificationRow>> findNonTerminalByUserId(String userId) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                List<NotificationRow> rows = new ArrayList<>();
                String sql = "SELECT " + COLUMNS + " FROM notifications " +
                    "WHERE user_id = ? AND status IN ('scheduled', 'sending', 'failed') " +
                    "ORDER BY scheduled_at ASC";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            rows.add(mapRow(rs));
                        }
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
                return rows;
            })
        );
    }

    /**
     * Find notifications by user id within a scheduled_at date range.
     * Uses the (scheduled_at, status) index.
     */
    public Future<List<NotificationRow>> findByUserIdAndDateRange(String userId,
                                                                  Instant from,
                                                                  Instant to) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                List<NotificationRow> rows = new ArrayList<>();
                String sql = "SELECT " + COLUMNS + " FROM notifications WHERE user_id = ? " +
                    "AND scheduled_at >= ? AND scheduled_at <= ? ORDER BY scheduled_at ASC";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, userId);
                    ps.setTimestamp(2, Timestamp.from(from));
                    ps.setTimestamp(3, Timestamp.from(to));
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            rows.add(mapRow(rs));
                        }
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
                return rows;
            })
        );
    }

    /**
     * Delete a notification row (used to roll back an orphaned schedule when
     * Temporal workflow start fails per T043 / FR-001 / FR-006).
     * Returns true if a row was deleted.
     */
    public Future<Boolean> delete(UUID id) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "DELETE FROM notifications WHERE id = ?";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setObject(1, id);
                    int updated = ps.executeUpdate();
                    return updated > 0;
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Cancel a notification: set status to 'cancelled'. Only allowed while the
     * notification is 'scheduled' or 'sending' (FR-007); delivered, failed and
     * cancelled are rejected. Returns true if a row was updated.
     */
    public Future<Boolean> cancel(UUID id) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                try (Connection conn = dataSource.getConnection()) {
                    conn.setAutoCommit(false);
                    try {
                        String status = lockStatus(conn, id);
                        if (!"scheduled".equals(status) && !"sending".equals(status)) {
                            conn.rollback();
                            return false;
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE notifications SET status = 'cancelled' WHERE id = ?")) {
                            ps.setObject(1, id);
                            ps.executeUpdate();
                        }
                        conn.commit();
                        return true;
                    } catch (SQLException e) {
                        conn.rollback();
                        throw e;
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Mark a notification as delivering (status = 'sending'), incrementing attempts.
     */
    public Future<Void> markSending(UUID id) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                try (Connection conn = dataSource.getConnection()) {
                    conn.setAutoCommit(false);
                    try {
                        String status = lockStatus(conn, id);
                        if (!"scheduled".equals(status) && !"sending".equals(status)
                            && !"failed".equals(status)) {
                            conn.rollback();
                            return null;
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE notifications SET status = 'sending', " +
                                "attempts = attempts + 1 WHERE id = ?")) {
                            ps.setObject(1, id);
                            ps.executeUpdate();
                        }
                        conn.commit();
                        return null;
                    } catch (SQLException e) {
                        conn.rollback();
                        throw e;
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Mark a notification delivered under a row lock. Only a 'sending' row can
     * win; a concurrent cancel that got the lock first makes this return false.
     */
    public Future<Boolean> deliver(UUID id, Instant deliveredAt) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                try (Connection conn = dataSource.getConnection()) {
                    conn.setAutoCommit(false);
                    try {
                        String status = lockStatus(conn, id);
                        if (!"sending".equals(status)) {
                            conn.rollback();
                            return false;
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE notifications SET status = 'delivered', " +
                                "delivered_at = ?, error_message = NULL WHERE id = ?")) {
                            ps.setTimestamp(1, Timestamp.from(deliveredAt));
                            ps.setObject(2, id);
                            ps.executeUpdate();
                        }
                        conn.commit();
                        return true;
                    } catch (SQLException e) {
                        conn.rollback();
                        throw e;
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Persist delivery outcome. delivered_at is set only when status is
     * 'delivered'; error_message only when status is 'failed' (never attempt
     * counters or cancellation notices).
     */
    public Future<Void> persistDelivery(UUID id, String status, Instant deliveredAt,
                                        String errorMessage) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql;
                boolean failure = "failed".equals(status) || "undelivered".equals(status);
                if ("delivered".equals(status)) {
                    sql = "UPDATE notifications SET status = 'delivered', " +
                        "delivered_at = ?, error_message = NULL WHERE id = ?";
                } else if (failure) {
                    sql = "UPDATE notifications SET status = ?, " +
                        "delivered_at = NULL, error_message = ? WHERE id = ?";
                } else {
                    sql = "UPDATE notifications SET status = ?, " +
                        "delivered_at = NULL, error_message = NULL WHERE id = ?";
                }
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    if ("delivered".equals(status)) {
                        ps.setTimestamp(1, deliveredAt != null ? Timestamp.from(deliveredAt) : null);
                        ps.setObject(2, id);
                    } else if (failure) {
                        ps.setString(1, status);
                        ps.setString(2, errorMessage);
                        ps.setObject(3, id);
                    } else {
                        ps.setString(1, status);
                        ps.setObject(2, id);
                    }
                    ps.executeUpdate();
                    return null;
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Find pending notifications eligible for redelivery on reconnect:
     * status 'sending' or 'scheduled' with delivered_at null.
     */
    public Future<List<NotificationRow>> findPendingDelivery() {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                List<NotificationRow> rows = new ArrayList<>();
                String sql = "SELECT " + COLUMNS + " FROM notifications " +
                    "WHERE status IN ('sending', 'scheduled') AND delivered_at IS NULL " +
                    "ORDER BY scheduled_at ASC";
                try (Connection conn = dataSource.getConnection();
                     PreparedStatement ps = conn.prepareStatement(sql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rows.add(mapRow(rs));
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
                return rows;
            })
        );
    }

    /**
     * Mark an external notification delivered under a row lock. Only a
     * 'sending' email/webpush row can win; a concurrent cancel or a WebSocket
     * row makes this return false.
     */
    public Future<Boolean> markExternalDelivered(UUID id, String providerMessageId) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                try (Connection conn = dataSource.getConnection()) {
                    conn.setAutoCommit(false);
                    try {
                        String[] row = lockStatusAndChannel(conn, id);
                        if (row == null || !"sending".equals(row[0])
                            || "websocket".equals(row[1])) {
                            conn.rollback();
                            return false;
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE notifications SET status = 'delivered', " +
                                "delivered_at = now(), error_message = NULL, error_code = NULL, " +
                                "provider_message_id = ? WHERE id = ?")) {
                            ps.setString(1, providerMessageId);
                            ps.setObject(2, id);
                            ps.executeUpdate();
                        }
                        conn.commit();
                        return true;
                    } catch (SQLException e) {
                        conn.rollback();
                        throw e;
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /** Mark an external notification failed under a row lock with a stable code. */
    public Future<Boolean> markExternalFailed(UUID id, String errorCode, String errorMessage) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                try (Connection conn = dataSource.getConnection()) {
                    conn.setAutoCommit(false);
                    try {
                        String[] row = lockStatusAndChannel(conn, id);
                        if (row == null || !"sending".equals(row[0])
                            || "websocket".equals(row[1])) {
                            conn.rollback();
                            return false;
                        }
                        try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE notifications SET status = 'failed', " +
                                "delivered_at = NULL, error_code = ?, error_message = ? " +
                                "WHERE id = ?")) {
                            ps.setString(1, errorCode);
                            ps.setString(2, errorMessage);
                            ps.setObject(3, id);
                            ps.executeUpdate();
                        }
                        conn.commit();
                        return true;
                    } catch (SQLException e) {
                        conn.rollback();
                        throw e;
                    }
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    private static String lockStatus(Connection conn, UUID id) throws SQLException {
        String[] row = lockStatusAndChannel(conn, id);
        return row == null ? null : row[0];
    }

    private static String[] lockStatusAndChannel(Connection conn, UUID id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
            "SELECT status, channel FROM notifications WHERE id = ? FOR UPDATE")) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                    ? new String[]{rs.getString("status"), rs.getString("channel")}
                    : null;
            }
        }
    }

    private static NotificationRow mapRow(ResultSet rs) throws SQLException {
        return new NotificationRow(
            (UUID) rs.getObject("id"),
            rs.getString("user_id"),
            rs.getString("title"),
            rs.getString("body"),
            rs.getTimestamp("scheduled_at") != null ? rs.getTimestamp("scheduled_at").toInstant() : null,
            rs.getString("status"),
            rs.getString("channel"),
            rs.getInt("attempts"),
            rs.getInt("max_attempts"),
            rs.getTimestamp("created_at") != null ? rs.getTimestamp("created_at").toInstant() : null,
            rs.getTimestamp("delivered_at") != null ? rs.getTimestamp("delivered_at").toInstant() : null,
            rs.getString("error_message"),
            rs.getString("temporal_workflow_id"),
            rs.getString("error_code"),
            rs.getString("provider_message_id")
        );
    }

    /** Immutable row representation of a notifications table record. */
    public record NotificationRow(
        UUID id,
        String userId,
        String title,
        String body,
        Instant scheduledAt,
        String status,
        String channel,
        int attempts,
        int maxAttempts,
        Instant createdAt,
        Instant deliveredAt,
        String errorMessage,
        String temporalWorkflowId,
        String errorCode,
        String providerMessageId
    ) {
        public NotificationRow(UUID id, String userId, String title, String body,
                               Instant scheduledAt, String status, String channel,
                               int attempts, int maxAttempts, Instant createdAt,
                               Instant deliveredAt, String errorMessage,
                               String temporalWorkflowId) {
            this(id, userId, title, body, scheduledAt, status, channel, attempts,
                maxAttempts, createdAt, deliveredAt, errorMessage, temporalWorkflowId,
                null, null);
        }
    }
}
