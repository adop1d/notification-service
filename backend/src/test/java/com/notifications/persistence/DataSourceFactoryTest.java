package com.notifications.persistence;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the shared Hikari data source and Flyway migration convergence
 * against a real PostgreSQL 16 instance.
 */
@Testcontainers
class DataSourceFactoryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notifications")
            .withUsername("notifications")
            .withPassword("notifications");

    private static HikariDataSource dataSource;

    @BeforeAll
    static void createDataSource() {
        dataSource = DataSourceFactory.create(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword(), null, 4, 1);
    }

    @AfterAll
    static void closeDataSource() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @Test
    void appliesTheConfiguredPoolBounds() throws SQLException {
        assertEquals(4, dataSource.getMaximumPoolSize());
        assertEquals(1, dataSource.getMinimumIdle());
        try (Connection connection = dataSource.getConnection()) {
            assertNotNull(connection.getMetaData().getDatabaseProductName());
        }
    }

    @Test
    void migrationsConvergeWhenRunTwice() throws SQLException {
        DataSourceFactory.migrate(dataSource);
        List<String> firstRun = appliedVersions();
        assertEquals(List.of("1", "2", "3", "4"), firstRun);

        DataSourceFactory.migrate(dataSource);

        assertEquals(firstRun, appliedVersions(), "a second migration run must be a no-op");
        assertTrue(tableExists("websocket_presence"));
        assertTrue(columnExists("notifications", "idempotency_key"));
        assertTrue(indexDefinition("websocket_presence").contains("last_seen_at"));
    }

    private static List<String> appliedVersions() throws SQLException {
        List<String> versions = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                 "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank")) {
            while (rows.next()) {
                versions.add(rows.getString(1));
            }
        }
        return versions;
    }

    private static boolean tableExists(String table) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                 "SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' "
                     + "AND table_name = '" + table + "'")) {
            return rows.next();
        }
    }

    private static boolean columnExists(String table, String column) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                 "SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' "
                     + "AND table_name = '" + table + "' AND column_name = '" + column + "'")) {
            return rows.next();
        }
    }

    private static String indexDefinition(String table) throws SQLException {
        StringBuilder definitions = new StringBuilder();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                 "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' "
                     + "AND tablename = '" + table + "'")) {
            while (rows.next()) {
                definitions.append(rows.getString(1)).append('\n');
            }
        }
        return definitions.toString();
    }
}
