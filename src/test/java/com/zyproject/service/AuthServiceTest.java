package com.zyproject.service;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceTest {
    private final Map<String, User> users = new HashMap<>();
    private final PasswordHasher hasher = new PasswordHasher(4);

    @Test
    void loginSucceedsOnlyWithTheRightPassword() {
        User author = new User(7, "author", hasher.hash("secret"), EnumSet.of(Role.AUTHOR), true);
        users.put("author", author);
        AuthService service = new AuthService(repository(), hasher);

        assertEquals(author, service.login(" author ", "secret").orElseThrow());
        assertTrue(service.login("author", "wrong").isEmpty());
        assertTrue(service.login("nobody", "secret").isEmpty());
        assertTrue(service.login("author", "").isEmpty());
    }

    @Test
    void disabledUsersCannotLogIn() {
        users.put("banned", new User(9, "banned", hasher.hash("secret"), EnumSet.of(Role.READER), false));

        assertTrue(new AuthService(repository(), hasher).login("banned", "secret").isEmpty());
    }

    private UserRepository repository() {
        return new UserRepository() {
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
                throw new UnsupportedOperationException();
            }
        };
    }
}
