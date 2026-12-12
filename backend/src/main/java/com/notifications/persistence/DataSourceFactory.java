package com.notifications.persistence;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;

import javax.sql.DataSource;
import java.util.Properties;

/**
 * Creates the single shared connection pool and applies the versioned schema.
 * Runtime credentials are DML-only; migrations run through the separate Job.
 */
public final class DataSourceFactory {

    private DataSourceFactory() {
    }

    public static HikariDataSource create(String url, String user, String password,
                                          String sslRootCertPath, int maxPoolSize, int minIdle) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(maxPoolSize);
        config.setMinimumIdle(minIdle);
        config.setPoolName("notifications");
        if (sslRootCertPath != null && !sslRootCertPath.isBlank()) {
            Properties properties = new Properties();
            properties.setProperty("sslrootcert", sslRootCertPath);
            config.setDataSourceProperties(properties);
        }
        return new HikariDataSource(config);
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load()
            .migrate();
    }
}
