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
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the ownership queries and the database row locks that decide
 * cancel-versus-deliver races across replicas.
 */
@Testcontainers
class NotificationRepositoryTest {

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
    void findByIdAndUserIdOnlyReturnsTheOwner() {
        UUID id = insert("owner-user");

        assertTrue(await(repository.findByIdAndUserId(id, "owner-user")).isPresent());
        assertTrue(await(repository.findByIdAndUserId(id, "other-user")).isEmpty());
    }

    @Test
    void listQueriesDoNotLeakAnotherUsersRows() {
        UUID ownerRow = insert("owner-user");
        UUID otherRow = insert("other-user");

        var ownerRows = await(repository.findByUserIdAndStatus("owner-user", null));

        assertEquals(1, ownerRows.size());
        assertEquals(ownerRow, ownerRows.get(0).id());
        assertFalse(ownerRows.stream().anyMatch(row -> row.id().equals(otherRow)));
    }

    @Test
    void deliverOnlySucceedsWhileSending() {
        UUID id = insert("owner-user");
        Instant deliveredAt = Instant.parse("2026-12-05T10:00:00Z");

        assertFalse(await(repository.deliver(id, deliveredAt)),
            "a scheduled row must not be marked delivered");
        assertEquals("scheduled", status(id));

        await(repository.markSending(id));
        assertTrue(await(repository.deliver(id, deliveredAt)));
        NotificationRepository.NotificationRow row = find(id);
        assertEquals("delivered", row.status());
        assertEquals(deliveredAt, row.deliveredAt());
    }

    @Test
    void cancelSucceedsOnlyForScheduledOrSendingRows() {
        UUID id = insert("owner-user");
        await(repository.markSending(id));
        assertTrue(await(repository.cancel(id)));
        assertEquals("cancelled", status(id));

        UUID delivered = insert("owner-user");
        await(repository.markSending(delivered));
        await(repository.deliver(delivered, Instant.now()));

        assertFalse(await(repository.cancel(delivered)),
            "a delivered row is final and cannot be cancelled");
        assertEquals("delivered", status(delivered));
    }

    @Test
    void cancelAndDeliverRaceHasExactlyOneWinner() {
        for (int attempt = 0; attempt < 5; attempt++) {
            UUID id = insert("owner-user");
            await(repository.markSending(id));

            CompletableFuture<Boolean> cancel = repository.cancel(id)
                .toCompletionStage().toCompletableFuture();
            CompletableFuture<Boolean> deliver = repository.deliver(id, Instant.now())
                .toCompletionStage().toCompletableFuture();
            CompletableFuture.allOf(cancel, deliver).join();

            boolean cancelled = cancel.join();
            boolean delivered = deliver.join();
            assertTrue(cancelled ^ delivered,
                "exactly one transaction must win the row lock on attempt " + attempt);
            assertEquals(cancelled ? "cancelled" : "delivered", status(id));
        }
    }

    @Test
    void concurrentMarkSendingCannotReviveACancelledRow() {
        for (int attempt = 0; attempt < 5; attempt++) {
            UUID id = insert("owner-user");

            CompletableFuture<Void> markSending = repository.markSending(id)
                .toCompletionStage().toCompletableFuture();
            CompletableFuture<Boolean> cancel = repository.cancel(id)
                .toCompletionStage().toCompletableFuture();
            CompletableFuture.allOf(markSending, cancel).join();

            assertEquals("cancelled", status(id),
                "cancel remains final even when markSending races it");
        }
    }

    private UUID insert(String userId) {
        UUID id = UUID.randomUUID();
        assertTrue(await(repository.insert(id, userId, "title", "body",
            Instant.now().plusSeconds(60), "websocket", "workflow-" + id, null)));
        return id;
    }

    private NotificationRepository.NotificationRow find(UUID id) {
        NotificationRepository.NotificationRow row = await(repository.findById(id)).orElse(null);
        assertNotNull(row, "expected notification " + id);
        return row;
    }

    private String status(UUID id) {
        return find(id).status();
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
