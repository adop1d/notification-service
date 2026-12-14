package com.notifications.persistence;

import com.zaxxer.hikari.HikariDataSource;
import io.vertx.core.Future;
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
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The terminal write is guarded by a row lock and the sending status, so a
 * duplicate provider callback cannot produce a second terminal state.
 */
@Testcontainers
class ExternalDeliveryExactlyOnceTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notifications")
            .withUsername("notifications")
            .withPassword("notifications");

    private static HikariDataSource dataSource;
    private static NotificationRepository repository;

    @BeforeAll
    static void createRepository() {
        dataSource = DataSourceFactory.create(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword(), null, 4, 1);
        DataSourceFactory.migrate(dataSource);
        repository = new NotificationRepository(dataSource);
    }

    @AfterAll
    static void closeDataSource() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @BeforeEach
    void clearNotifications() {
        execute("TRUNCATE TABLE notifications");
    }

    @Test
    void duplicateDeliveredWritesKeepOneTerminalRow() {
        UUID id = insert("email");
        await(repository.markSending(id));

        assertTrue(await(repository.markExternalDelivered(id, "provider-1")));
        assertFalse(await(repository.markExternalDelivered(id, "provider-2")));
        assertFalse(await(repository.markExternalFailed(id, "provider_rejected", "no")));

        NotificationRepository.NotificationRow row = await(repository.findById(id)).orElseThrow();
        assertEquals("delivered", row.status());
        assertEquals("provider-1", row.providerMessageId());
        assertNull(row.errorCode());
    }

    @Test
    void aSendingRowAcceptsOnlyOneTerminalOutcome() {
        UUID id = insert("webpush");
        await(repository.markSending(id));

        assertTrue(await(repository.markExternalFailed(id, "destination_invalid", "gone")));
        assertFalse(await(repository.markExternalDelivered(id, "late")));
        assertFalse(await(repository.markExternalFailed(id, "provider_unavailable", "late")));

        NotificationRepository.NotificationRow row = await(repository.findById(id)).orElseThrow();
        assertEquals("failed", row.status());
        assertEquals("destination_invalid", row.errorCode());
        assertNull(row.providerMessageId());
        assertNotEquals("undelivered", row.status());
    }

    @Test
    void aWebSocketRowCannotUseExternalTerminalWrites() {
        UUID id = UUID.randomUUID();
        assertTrue(await(repository.insert(id, "user-1", "title", "body",
            Instant.now().plusSeconds(60), "websocket", "workflow-" + id, null)));
        await(repository.markSending(id));

        assertFalse(await(repository.markExternalDelivered(id, "provider-1")));
        assertEquals("sending", await(repository.findById(id)).orElseThrow().status());
    }

    private UUID insert(String channel) {
        UUID id = UUID.randomUUID();
        assertTrue(await(repository.insert(id, "user-1", "title", "body",
            Instant.now().plusSeconds(60), channel, 5, "workflow-" + id, null)));
        return id;
    }

    private static <T> T await(Future<T> future) {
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
