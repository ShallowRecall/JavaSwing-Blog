package com.zyproject.config;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppConfigTest {
    @Test
    void systemPropertyOverridesEnvironment() {
        AppConfig config = AppConfig.from(
                Map.of("blog.db.url", "jdbc:test", "blog.db.max-pool-size", "4"),
                Map.of("BLOG_DB_URL", "jdbc:environment", "BLOG_DB_USER", "tester"));

        assertEquals("jdbc:test", config.databaseUrl());
        assertEquals("tester", config.databaseUser());
        assertEquals(4, config.maxPoolSize());
    }

    @Test
    void invalidPoolSettingsFailFast() {
        assertThrows(IllegalArgumentException.class,
                () -> new AppConfig("jdbc:test", "tester", "", "flatlaf-light", 2, 3));
    }

    @Test
    void defaultUrlCanLogIntoMysql8() {
        AppConfig config = AppConfig.from(Map.of(), Map.of());

        assertEquals("root", config.databaseUser());
        // MySQL 8 asks for the server's public key on a first login that is not encrypted.
        assertTrue(config.databaseUrl().endsWith("&useSSL=false&allowPublicKeyRetrieval=true"));
    }
}
