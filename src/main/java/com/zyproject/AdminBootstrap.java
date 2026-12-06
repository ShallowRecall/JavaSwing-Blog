package com.zyproject;

import com.zyproject.config.AppConfig;
import com.zyproject.db.Database;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;

import java.io.Console;
import java.util.Arrays;
import java.util.Locale;

/**
 * Creates the first accounts from an interactive terminal, so no password ever lives in source or migration files.
 * Use it for the first administrator and, until the UI offers user management, for the first authors and readers.
 */
public final class AdminBootstrap {
    private AdminBootstrap() {
    }

    public static void main(String[] args) {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException("Run AdminBootstrap from an interactive terminal so the password is not echoed");
        }

        String username = console.readLine("Username: ");
        char[] password = console.readPassword("Password: ");
        char[] confirmation = console.readPassword("Confirm password: ");
        String roleAnswer = console.readLine("Role ADMIN, AUTHOR or READER [ADMIN]: ");
        try {
            if (username == null || username.isBlank()) {
                throw new IllegalArgumentException("A username is required");
            }
            if (password == null || password.length == 0) {
                throw new IllegalArgumentException("A password is required");
            }
            if (!Arrays.equals(password, confirmation)) {
                throw new IllegalArgumentException("Passwords do not match");
            }
            Role role = parseRole(roleAnswer);
            String name = username.trim();

            AppConfig config = AppConfig.fromSystemProperties();
            try (Database database = Database.openAndMigrate(config)) {
                UserRepository users = new JdbcUserRepository(database.dataSource());
                if (users.findByUsername(name).isPresent()) {
                    console.printf("Username '%s' already exists; nothing was created.%n", name);
                    return;
                }
                User user = users.create(name, new PasswordHasher().hash(password), role);
                console.printf("Created %s '%s' with id %d.%n", role.name().toLowerCase(Locale.ROOT),
                        user.username(), user.id());
            }
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
            if (confirmation != null) {
                Arrays.fill(confirmation, '\0');
            }
        }
    }

    private static Role parseRole(String answer) {
        if (answer == null || answer.isBlank()) {
            return Role.ADMIN;
        }
        try {
            return Role.valueOf(answer.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Unknown role '" + answer.trim() + "'; use ADMIN, AUTHOR or READER");
        }
    }
}
