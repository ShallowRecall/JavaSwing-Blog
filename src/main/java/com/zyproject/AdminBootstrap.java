package com.zyproject;

import com.zyproject.config.AppConfig;
import com.zyproject.db.Database;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.jdbc.JdbcUserRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import com.zyproject.ui.AccountPrompt;
import com.zyproject.ui.DefaultThemeProvider;
import com.zyproject.ui.StartupError;

import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Creates the first accounts, so no password ever lives in source or migration files.
 * Use it for the first administrator and, until the UI offers user management, for the first authors and readers.
 * In an interactive terminal, as with {@code mvn exec:java}, it asks there. Without one, as in an IDE's run window,
 * it opens a form.
 */
public final class AdminBootstrap {
    private AdminBootstrap() {
    }

    public static void main(String[] args) {
        Console console = System.console();
        if (console != null) {
            fromTerminal(console);
        } else if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Run AdminBootstrap from an interactive terminal or a desktop session "
                    + "so the password is not echoed");
        } else {
            fromDialog();
        }
    }

    /** The prompts stay here, where the terminal can turn off echoing. */
    private static void fromTerminal(Console console) {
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
                Optional<User> created = create(users, name, password, role);
                if (created.isEmpty()) {
                    console.printf("Username '%s' already exists; nothing was created.%n", name);
                    return;
                }
                console.printf("Created %s '%s' with id %d.%n", role.name().toLowerCase(Locale.ROOT),
                        created.get().username(), created.get().id());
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

    /** Asks in a form, because an IDE's run window has no terminal to type a password into. */
    private static void fromDialog() {
        try {
            AppConfig config = AppConfig.fromSystemProperties();
            new DefaultThemeProvider(config.uiTheme()).install();
            try (Database database = Database.openAndMigrate(config)) {
                createByAsking(new JdbcUserRepository(database.dataSource()), AccountPrompt::ask)
                        .ifPresent(AccountPrompt::announce);
            }
        } catch (RuntimeException failure) {
            StartupError.showAndWait("创建账号失败", failure);
            throw failure;
        }
    }

    /** Creates the account with a hash of the password, or returns empty when the username is already taken. */
    static Optional<User> create(UserRepository users, String username, char[] password, Role role) {
        if (users.findByUsername(username).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(users.create(username, new PasswordHasher().hash(password), role));
    }

    /** Asks until an account is created or the operator cancels. ask gets the last username and why it reopened. */
    static Optional<User> createByAsking(UserRepository users,
                                         BiFunction<String, String, AccountPrompt.Answer> ask) {
        String username = "";
        String problem = null;
        while (true) {
            AccountPrompt.Answer answer = ask.apply(username, problem);
            if (answer == null) {
                return Optional.empty();
            }
            username = answer.username();
            try {
                Optional<User> created = create(users, username, answer.password(), answer.role());
                if (created.isPresent()) {
                    return created;
                }
                problem = AccountPrompt.takenName(username);
            } finally {
                Arrays.fill(answer.password(), '\0');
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
