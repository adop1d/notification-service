package com.notifications.persistence;

import com.notifications.persistence.DeliveryDestinationRepository.DeliveryDestination;
import com.notifications.persistence.DeliveryDestinationRepository.DestinationRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class DeliveryDestinationRepositoryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notifications")
            .withUsername("notifications")
            .withPassword("notifications");

    private static DataSource dataSource;
    private static DeliveryDestinationRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        if (dataSource == null) {
            dataSource = DataSourceFactory.create(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword(), null, 2, 1);
            DataSourceFactory.migrate(dataSource);
            repository = new DeliveryDestinationRepository(dataSource);
        }
        try (Connection conn = dataSource.getConnection();
             Statement statement = conn.createStatement()) {
            statement.execute("TRUNCATE delivery_destinations");
        }
    }

    @Test
    void upsertEmailStoresMaskedHintAndFindsTheActiveRow() {
        DestinationRow row = await(repository.upsertEmailConsent("user-1", "alice@example.com"));

        assertEquals("alice@example.com", row.destinationValue());
        assertEquals("a***@example.com", row.displayHint());
        assertEquals("active", row.status());
        assertEquals("alice@example.com",
            await(repository.findActive("user-1", "email")).orElseThrow().destinationValue());
    }

    @Test
    void newRegistrationRevokesThePreviousActiveDestination() {
        DestinationRow first = await(repository.upsertEmailConsent("user-1", "first@example.com"));
        DestinationRow second = await(repository.upsertEmailConsent("user-1", "second@example.com"));

        DestinationRow active = await(repository.findActive("user-1", "email")).orElseThrow();
        assertEquals(second.id(), active.id());
        assertEquals("second@example.com", active.destinationValue());
        assertNotEquals(first.id(), second.id());
    }

    @Test
    void revokeRemovesTheActiveDestinationWithoutDeletingHistory() {
        await(repository.upsertEmailConsent("user-1", "alice@example.com"));

        assertTrue(await(repository.revoke("user-1", "email")));
        assertTrue(await(repository.findActive("user-1", "email")).isEmpty());
        assertFalse(await(repository.revoke("user-1", "email")), "already revoked");
    }

    @Test
    void markInvalidMakesTheDestinationUnavailable() {
        DestinationRow row = await(repository.upsertWebPushToken("user-1", "device-token-123456"));

        await(repository.markInvalid(row.id()));

        assertTrue(await(repository.findActive("user-1", "webpush")).isEmpty());
    }

    @Test
    void destinationsAreIsolatedByUserAndChannel() {
        await(repository.upsertEmailConsent("user-1", "alice@example.com"));
        await(repository.upsertWebPushToken("user-1", "device-token-123456"));
        await(repository.upsertEmailConsent("user-2", "bob@example.com"));

        assertTrue(await(repository.findActive("user-1", "email")).isPresent());
        assertTrue(await(repository.findActive("user-1", "webpush")).isPresent());
        assertEquals("bob@example.com",
            await(repository.findActive("user-2", "email")).orElseThrow().destinationValue());
        assertTrue(await(repository.findActive("user-2", "webpush")).isEmpty());
    }

    @Test
    void maskedProjectionNeverExposesTheDestinationValue() {
        DestinationRow row = await(repository.upsertEmailConsent("user-1", "alice@example.com"));

        DeliveryDestination masked = DeliveryDestination.from(row);

        assertEquals("a***@example.com", masked.displayHint());
        assertFalse(masked.toString().contains("alice@example.com"));
    }

    @Test
    void masksTokensAndEmails() {
        assertEquals("a***@example.com", DeliveryDestinationRepository.maskEmail("alice@example.com"));
        assertEquals("***123456", DeliveryDestinationRepository.maskToken("device-token-123456"));
        assertEquals("***abc", DeliveryDestinationRepository.maskToken("abc"));
        assertEquals("", DeliveryDestinationRepository.maskEmail(null));
    }

    private static <T> T await(io.vertx.core.Future<T> future) {
        return future.toCompletionStage().toCompletableFuture().join();
    }
}
