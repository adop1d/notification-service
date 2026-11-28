package com.notifications.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import io.vertx.core.Future;

/**
 * PostgreSQL-backed repository for the notifications table per data-model.md.
 * All methods are non-blocking: JDBC calls run on Vert.x worker thread pool
 * and results are returned as Vert.x Futures.
 */
public class NotificationRepository {

    private final String url;
    private final String user;
    private final String password;

    public NotificationRepository(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    /**
     * Insert a new notification with status 'scheduled'.
     */
    public Future<Void> insert(UUID id, String userId, String title, String body,
                               Instant scheduledAt, String channel,
                               String temporalWorkflowId) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "INSERT INTO notifications " +
                    "(id, user_id, title, body, scheduled_at, status, channel, " +
                    "attempts, max_attempts, created_at, temporal_workflow_id) " +
                    "VALUES (?, ?, ?, ?, ?, 'scheduled', ?, 0, 5, now(), ?)";
                try (Connection conn = connection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setObject(1, id);
                    ps.setString(2, userId);
                    ps.setString(3, title);
                    ps.setString(4, body);
                    ps.setTimestamp(5, Timestamp.from(scheduledAt));
                    ps.setString(6, channel);
                    ps.setString(7, temporalWorkflowId);
                    ps.executeUpdate();
                    return null;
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
                String sql = "SELECT id, user_id, title, body, scheduled_at, status, channel, " +
                    "attempts, max_attempts, created_at, delivered_at, error_message, " +
                    "temporal_workflow_id FROM notifications WHERE user_id = ?";
                List<Object> params = new ArrayList<>();
                params.add(userId);
                if (status != null && !status.isBlank()) {
                    sql += " AND status = ?";
                    params.add(status);
                }
                sql += " ORDER BY scheduled_at ASC";
                try (Connection conn = connection();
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
     * Find notifications by user id within a scheduled_at date range.
     * Uses the (scheduled_at, status) index.
     */
    public Future<List<NotificationRow>> findByUserIdAndDateRange(String userId,
                                                                  Instant from,
                                                                  Instant to) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                List<NotificationRow> rows = new ArrayList<>();
                String sql = "SELECT id, user_id, title, body, scheduled_at, status, channel, " +
                    "attempts, max_attempts, created_at, delivered_at, error_message, " +
                    "temporal_workflow_id FROM notifications WHERE user_id = ? " +
                    "AND scheduled_at >= ? AND scheduled_at <= ? ORDER BY scheduled_at ASC";
                try (Connection conn = connection();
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
                try (Connection conn = connection();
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
     * Cancel a notification: set status to 'cancelled'. Only allowed when status is 'scheduled'.
     * Returns true if a row was updated, false if not found or not cancellable.
     */
    public Future<Boolean> cancel(UUID id) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "UPDATE notifications SET status = 'cancelled' " +
                    "WHERE id = ? AND status = 'scheduled'";
                try (Connection conn = connection();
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
     * Mark a notification as delivering (status = 'sending'), incrementing attempts.
     */
    public Future<Void> markSending(UUID id) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "UPDATE notifications SET status = 'sending', " +
                    "attempts = attempts + 1 WHERE id = ? AND status IN ('scheduled', 'failed')";
                try (Connection conn = connection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setObject(1, id);
                    ps.executeUpdate();
                    return null;
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            })
        );
    }

    /**
     * Persist delivery outcome: status 'delivered' or 'failed' with delivered_at.
     */
    public Future<Void> persistDelivery(UUID id, String status, Instant deliveredAt,
                                        String errorMessage) {
        return Future.fromCompletionStage(
            CompletableFuture.supplyAsync(() -> {
                String sql = "UPDATE notifications SET status = ?, delivered_at = ?," +
                    " error_message = ? WHERE id = ?";
                try (Connection conn = connection();
                     PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, status);
                    ps.setTimestamp(2, deliveredAt != null ? Timestamp.from(deliveredAt) : null);
                    ps.setString(3, errorMessage);
                    ps.setObject(4, id);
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
                String sql = "SELECT id, user_id, title, body, scheduled_at, status, channel, " +
                    "attempts, max_attempts, created_at, delivered_at, error_message, " +
                    "temporal_workflow_id FROM notifications " +
                    "WHERE status IN ('sending', 'scheduled') AND delivered_at IS NULL " +
                    "ORDER BY scheduled_at ASC";
                try (Connection conn = connection();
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
            rs.getString("temporal_workflow_id")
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
        String temporalWorkflowId
    ) {}
}
