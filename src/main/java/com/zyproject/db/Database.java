package com.zyproject.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zyproject.config.AppConfig;
import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

/** Owns the application connection pool and database migrations. */
public final class Database implements AutoCloseable {
    private final HikariDataSource dataSource;

    private Database(HikariDataSource dataSource) {
        this.dataSource = dataSource;
    }

    public static HikariDataSource createDataSource(AppConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setJdbcUrl(config.databaseUrl());
        hikari.setUsername(config.databaseUser());
        hikari.setPassword(config.databasePassword());
        hikari.setMaximumPoolSize(config.maxPoolSize());
        hikari.setMinimumIdle(config.minIdle());
        hikari.setPoolName("java-swing-blog");
        hikari.setAutoCommit(true);
        hikari.addDataSourceProperty("cachePrepStmts", "true");
        hikari.addDataSourceProperty("prepStmtCacheSize", "250");
        hikari.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        return new HikariDataSource(hikari);
    }

    public static Database open(AppConfig config) {
        return new Database(createDataSource(config));
    }

    public static Database openAndMigrate(AppConfig config) {
        Database database = open(config);
        try {
            database.migrate();
            return database;
        } catch (RuntimeException failure) {
            database.close();
            throw failure;
        }
    }

    public static void migrate(DataSource dataSource) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .validateMigrationNaming(true)
                .load()
                .migrate();
    }

    public void migrate() {
        migrate(dataSource);
    }

    public DataSource dataSource() {
        return dataSource;
    }

    public HikariDataSource hikariDataSource() {
        return dataSource;
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
