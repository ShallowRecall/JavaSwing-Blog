package com.zyproject.config;

import java.util.Map;

/** Immutable runtime configuration with system-property-over-environment precedence. */
public record AppConfig(String databaseUrl, String databaseUser, String databasePassword,
                        String uiTheme, int maxPoolSize, int minIdle) {
    public static final String DEFAULT_DATABASE_URL =
            "jdbc:mysql://localhost:3306/db_blog?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC"
                    + "&useSSL=false&allowPublicKeyRetrieval=true";

    public AppConfig {
        if (databaseUrl == null || databaseUrl.isBlank()) {
            throw new IllegalArgumentException("databaseUrl is required");
        }
        if (databaseUser == null || databaseUser.isBlank()) {
            throw new IllegalArgumentException("databaseUser is required");
        }
        databasePassword = databasePassword == null ? "" : databasePassword;
        uiTheme = uiTheme == null || uiTheme.isBlank() ? "flatlaf-light" : uiTheme.trim();
        if (maxPoolSize < 1) {
            throw new IllegalArgumentException("maxPoolSize must be positive");
        }
        if (minIdle < 0 || minIdle > maxPoolSize) {
            throw new IllegalArgumentException("minIdle must be between zero and maxPoolSize");
        }
    }

    public static AppConfig fromSystemProperties() {
        return from(System.getProperties(), System.getenv());
    }

    static AppConfig from(Map<?, ?> properties, Map<String, String> environment) {
        String url = Settings.value(properties, environment, "blog.db.url", "BLOG_DB_URL", DEFAULT_DATABASE_URL);
        String user = Settings.value(properties, environment, "blog.db.user", "BLOG_DB_USER", "root");
        String password = Settings.value(properties, environment, "blog.db.password", "BLOG_DB_PASSWORD", "");
        String theme = Settings.value(properties, environment, "blog.ui.theme", "BLOG_UI_THEME", "flatlaf-light");
        int maxPool = Settings.intValue(properties, environment, "blog.db.max-pool-size", "BLOG_DB_MAX_POOL_SIZE", 10);
        int minIdle = Settings.intValue(properties, environment, "blog.db.min-idle", "BLOG_DB_MIN_IDLE", 2);
        return new AppConfig(url, user, password, theme, maxPool, minIdle);
    }
}
