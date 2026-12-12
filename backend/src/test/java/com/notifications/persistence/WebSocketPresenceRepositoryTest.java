package com.notifications.persistence;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class WebSocketPresenceRepositoryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notifications")
            .withUsername("notifications")
            .withPassword("notifications");

    private static HikariDataSource dataSource;
    private static WebSocketPresenceRepository repository;

    @BeforeAll
    static void createRepository() {
        dataSource = DataSourceFactory.create(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword(), null, 4, 1);
        DataSourceFactory.migrate(dataSource);
        repository = new WebSocketPresenceRepository(dataSource);
    }

    @AfterAll
    static void closeDataSource() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @BeforeEach
    void clearPresence() {
        execute("TRUNCATE TABLE websocket_presence");
    }

    @Test
    void replacementSocketOwnsPresenceAndOldInstanceCannotHeartbeatOrDelete() {
        await(repository.connect("user-1", "instance-a"));
        await(repository.connect("user-1", "instance-b"));

        assertFalse(await(repository.heartbeat("user-1", "instance-a")));
        assertTrue(await(repository.heartbeat("user-1", "instance-b")));
        assertFalse(await(repository.disconnect("user-1", "instance-a")));
        assertTrue(await(repository.disconnect("user-1", "instance-b")));
        assertFalse(await(repository.isPresent("user-1")));
    }

    @Test
    void staleRowsAreNotPresentAndAreCleanedUp() {
        await(repository.connect("user-1", "instance-a"));
        execute("UPDATE websocket_presence SET last_seen_at = now() - interval '2 minutes'");

        assertFalse(await(repository.isPresent("user-1")));
        assertEquals(1, await(repository.deleteStale()));
        assertEquals(0, await(repository.deleteStale()));
    }

    @Test
    void freshRowsArePresentAndSurviveCleanup() {
        await(repository.connect("user-1", "instance-a"));

        assertTrue(await(repository.isPresent("user-1")));
        assertEquals(0, await(repository.deleteStale()));
        assertTrue(await(repository.isPresent("user-1")));
    }

    private static <T> T await(io.vertx.core.Future<T> future) {
        return future.toCompletionStage().toCompletableFuture().join();
    }

    private static void execute(String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
