package com.zyproject;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import com.zyproject.ui.AccountPrompt;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminBootstrapTest {
    private final Map<String, User> users = new HashMap<>();
    private final UserRepository repository = new UserRepository() {
        @Override
        public Optional<User> findByUsername(String username) {
            return Optional.ofNullable(users.get(username));
        }

        @Override
        public Optional<User> findById(long id) {
            return users.values().stream().filter(user -> user.id() == id).findFirst();
        }

        @Override
        public User create(String username, String passwordHash, Role role) {
            User user = new User(users.size() + 1L, username, passwordHash, EnumSet.of(role), true);
            users.put(username, user);
            return user;
        }
    };

    @Test
    void aTakenUsernameCreatesNothing() {
        repository.create("admin", "existing hash", Role.ADMIN);

        assertTrue(AdminBootstrap.create(repository, "admin", "secret".toCharArray(), Role.ADMIN).isEmpty());
        assertEquals("existing hash", users.get("admin").passwordHash());
    }

    @Test
    void createStoresAHashThatVerifiesAndIsNotThePassword() {
        User user = AdminBootstrap.create(repository, "admin", "correct horse".toCharArray(), Role.READER)
                .orElseThrow();

        assertEquals(1, user.id());
        assertEquals(EnumSet.of(Role.READER), user.roles());
        assertTrue(new PasswordHasher().verify("correct horse", user.passwordHash()));
        assertFalse(user.passwordHash().contains("correct horse"));
    }

    @Test
    void cancellingTheFormCreatesNothing() {
        assertTrue(AdminBootstrap.createByAsking(repository, (username, problem) -> null).isEmpty());
        assertTrue(users.isEmpty());
    }

    @Test
    void aTakenUsernameReopensTheFormAndNoPasswordOutlivesTheAttempt() {
        repository.create("admin", "existing hash", Role.ADMIN);
        char[] firstPassword = "first attempt".toCharArray();
        char[] secondPassword = "second attempt".toCharArray();
        List<String> usernames = new ArrayList<>();
        List<String> problems = new ArrayList<>();

        User created = AdminBootstrap.createByAsking(repository, (username, problem) -> {
            usernames.add(username);
            problems.add(problem);
            return usernames.size() == 1
                    ? new AccountPrompt.Answer("admin", firstPassword, Role.ADMIN)
                    : new AccountPrompt.Answer("root", secondPassword, Role.AUTHOR);
        }).orElseThrow();

        assertEquals("root", created.username());
        assertEquals(EnumSet.of(Role.AUTHOR), created.roles());
        assertEquals(List.of("", "admin"), usernames);
        assertEquals(Arrays.asList(null, AccountPrompt.takenName("admin")), problems);
        assertTrue(new PasswordHasher().verify("second attempt", created.passwordHash()));
        assertArrayEquals(new char[firstPassword.length], firstPassword);
        assertArrayEquals(new char[secondPassword.length], secondPassword);
    }
}
