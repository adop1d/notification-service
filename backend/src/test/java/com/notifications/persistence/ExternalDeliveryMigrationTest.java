package com.notifications.persistence;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Applies V1..V3 with legacy data, then V4, and checks the additive schema. */
@Testcontainers
class ExternalDeliveryMigrationTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notifications")
            .withUsername("notifications")
            .withPassword("notifications");

    private static DataSource dataSource;

    @BeforeAll
    static void migrateWithLegacyRows() throws SQLException {
        dataSource = DataSourceFactory.create(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword(), null, 2, 1);
        Flyway.configure().dataSource(dataSource)
            .target(MigrationVersion.fromVersion("3")).load().migrate();
        try (Connection conn = dataSource.getConnection();
             Statement statement = conn.createStatement()) {
            statement.execute("INSERT INTO notifications (id, user_id, title, body, scheduled_at, "
                + "status, channel) VALUES ('" + UUID.randomUUID() + "', 'legacy-user', 'old', "
                + "'body', now(), 'delivered', 'websocket')");
        }
        DataSourceFactory.migrate(dataSource);
    }

    @Test
    void createsDeliveryDestinationsWithPartialUniqueActiveIndex() throws SQLException {
        assertTrue(tableExists("delivery_destinations"));
        String indexes = indexDefinitions("delivery_destinations");
        assertTrue(indexes.contains("delivery_destinations_one_active"), indexes);
        assertTrue(indexes.contains("UNIQUE"), indexes);
        assertTrue(columnExists("delivery_destinations", "consented_at"));
        assertTrue(columnExists("delivery_destinations", "display_hint"));
    }

    @Test
    void addsErrorAndProviderColumnsToNotifications() throws SQLException {
        assertTrue(columnExists("notifications", "error_code"));
        assertTrue(columnExists("notifications", "provider_message_id"));
        assertTrue(indexDefinitions("notifications").contains("notifications_channel_status"));
    }

    @Test
    void legacyRowsStayValidAndKeepTheirWebsocketChannel() throws SQLException {
        try (Connection conn = dataSource.getConnection();
             Statement statement = conn.createStatement();
             ResultSet rows = statement.executeQuery(
                 "SELECT channel, error_code, provider_message_id FROM notifications "
                     + "WHERE user_id = 'legacy-user'")) {
            assertTrue(rows.next());
            assertEquals("websocket", rows.getString(1));
            assertNull(rows.getString(2));
            assertNull(rows.getString(3));
        }
    }

    @Test
    void rejectsUnknownChannels() {
        assertThrows(SQLException.class, () -> {
            try (Connection conn = dataSource.getConnection();
                 Statement statement = conn.createStatement()) {
                statement.execute("INSERT INTO notifications (id, user_id, title, body, "
                    + "scheduled_at, status, channel) VALUES ('" + UUID.randomUUID()
                    + "', 'u', 't', 'b', now(), 'scheduled', 'sms')");
            }
        });
    }

    private static boolean tableExists(String table) throws SQLException {
        return exists("SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' "
            + "AND table_name = '" + table + "'");
    }

    private static boolean columnExists(String table, String column) throws SQLException {
        return exists("SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' "
            + "AND table_name = '" + table + "' AND column_name = '" + column + "'");
    }

    private static boolean exists(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            return rows.next();
        }
    }

    private static String indexDefinitions(String table) throws SQLException {
        StringBuilder definitions = new StringBuilder();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                 "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' AND tablename = '"
                     + table + "'")) {
            while (rows.next()) {
                definitions.append(rows.getString(1)).append('\n');
            }
        }
        return definitions.toString();
    }
}
