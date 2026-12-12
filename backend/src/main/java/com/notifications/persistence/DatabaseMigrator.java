package com.notifications.persistence;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

import java.util.Map;

/**
 * One-shot Flyway entry point for the migration Job / Compose service.
 * Uses MIGRATION_* variables so the runtime user stays DML-only.
 */
public final class DatabaseMigrator {

    private DatabaseMigrator() {}

    public static void main(String[] args) {
        Map<String, String> env = System.getenv();
        String url = required(env, "MIGRATION_POSTGRES_URL");
        String user = required(env, "MIGRATION_POSTGRES_USER");
        String password = required(env, "MIGRATION_POSTGRES_PASSWORD");

        try {
            Flyway flyway = Flyway.configure()
                .dataSource(url, user, password)
                .locations("classpath:db/migration")
                .load();
            MigrateResult result = flyway.migrate();
            System.out.println("Flyway migrated to version " + result.targetSchemaVersion
                + " (" + result.migrationsExecuted + " migration(s) executed)");
        } catch (RuntimeException e) {
            System.err.println("Flyway migration failed: " + e.getMessage());
            System.exit(1);
        }
    }

    private static String required(Map<String, String> env, String name) {
        String value = env.get(name);
        if (value == null || value.isBlank()) {
            System.err.println("Missing required migration variable: " + name);
            System.exit(1);
        }
        return value;
    }
}
