package com.notifications.persistence;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;

import io.vertx.core.Future;

/**
 * Global WebSocket presence shared by API replicas. Presence is advisory:
 * it lets the worker know that some replica may hold a socket, but it never
 * authorizes a delivery write.
 */
public class WebSocketPresenceRepository {

    /** Rows older than this are treated as disconnected. */
    public static final long STALE_SECONDS = 90;

    private final DataSource dataSource;

    public WebSocketPresenceRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Upsert presence on a successful upgrade; a replacement socket wins. */
    public Future<Void> connect(String userId, String instanceId) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "INSERT INTO websocket_presence " +
                "(user_id, instance_id, connected_at, last_seen_at) " +
                "VALUES (?, ?, now(), now()) " +
                "ON CONFLICT (user_id) DO UPDATE SET " +
                "instance_id = EXCLUDED.instance_id, " +
                "connected_at = EXCLUDED.connected_at, " +
                "last_seen_at = EXCLUDED.last_seen_at";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, userId);
                ps.setString(2, instanceId);
                ps.executeUpdate();
                return null;
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    /** Refresh last_seen_at only while this replica still owns the row. */
    public Future<Boolean> heartbeat(String userId, String instanceId) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "UPDATE websocket_presence SET last_seen_at = now() " +
                "WHERE user_id = ? AND instance_id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, userId);
                ps.setString(2, instanceId);
                return ps.executeUpdate() > 0;
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    /** Delete on close only while this replica still owns the row. */
    public Future<Boolean> disconnect(String userId, String instanceId) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "DELETE FROM websocket_presence WHERE user_id = ? AND instance_id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, userId);
                ps.setString(2, instanceId);
                return ps.executeUpdate() > 0;
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    /** True when any replica reported this user within the stale window. */
    public Future<Boolean> isPresent(String userId) {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT 1 FROM websocket_presence WHERE user_id = ? " +
                "AND last_seen_at > now() - make_interval(secs => ?)";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, userId);
                ps.setLong(2, STALE_SECONDS);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }

    /** Remove rows last seen before the stale window. Returns rows deleted. */
    public Future<Integer> deleteStale() {
        return Future.fromCompletionStage(CompletableFuture.supplyAsync(() -> {
            String sql = "DELETE FROM websocket_presence " +
                "WHERE last_seen_at < now() - make_interval(secs => ?)";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, STALE_SECONDS);
                return ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }));
    }
}
