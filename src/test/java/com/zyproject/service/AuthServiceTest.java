package com.zyproject.service;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceTest {
    private static final String PASSWORD = "a-password";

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

    @Test
    void anAccountIsOnlyFoundWhileItCanStillSignIn() {
        User reader = new User(8, "reader", hasher.hash(PASSWORD), EnumSet.of(Role.READER), true);
        users.put("reader", reader);
        users.put("banned", new User(9, "banned", hasher.hash(PASSWORD), EnumSet.of(Role.READER), false));
        AuthService service = new AuthService(repository(), hasher);

        assertEquals(Optional.of(reader), service.account(8));
        assertTrue(service.account(9).isEmpty());
        assertTrue(service.account(10).isEmpty());
    }

    @Test
    void registerCreatesAReaderWhoCanSignIn() {
        AuthService service = new AuthService(repository(), hasher);

        User reader = service.register(" reader.一 ", PASSWORD.toCharArray());

        assertEquals("reader.一", reader.username());
        assertEquals(EnumSet.of(Role.READER), reader.roles());
        assertTrue(reader.enabled());
        assertTrue(hasher.verify(PASSWORD, reader.passwordHash()));
        assertFalse(reader.passwordHash().contains(PASSWORD));
        assertEquals(reader, service.login("reader.一", PASSWORD).orElseThrow());
    }

    @Test
    void registerSaysWhatIsWrongWithAName() {
        AuthService service = new AuthService(repository(), hasher);

        for (String name : List.of("", "   ", "a", "1abc", "-abc", "_abc", ".abc", "with space", "有 空格", "<b>",
                "a@b", "x".repeat(33))) {
            BusinessRuleException problem = assertThrows(BusinessRuleException.class,
                    () -> service.register(name, PASSWORD.toCharArray()), "'" + name + "'");
            assertTrue(problem.getMessage().contains("用户名"), name);
        }
        assertTrue(users.isEmpty());
    }

    @Test
    void registerSaysWhatIsWrongWithAPassword() {
        AuthService service = new AuthService(repository(), hasher);

        // Too short, one byte over BCrypt's 72, and one three-byte character over them.
        for (String password : List.of("short", "a".repeat(73), "密".repeat(25))) {
            BusinessRuleException problem = assertThrows(BusinessRuleException.class,
                    () -> service.register("reader", password.toCharArray()), password);
            assertTrue(problem.getMessage().contains("密码"));
        }
        assertTrue(users.isEmpty());
        assertEquals("reader", service.register("reader", "密".repeat(24).toCharArray()).username());
    }

    @Test
    void registerRefusesANameThatIsTakenNowOrByTheTimeTheRowIsWritten() {
        users.put("taken", new User(5, "taken", hasher.hash(PASSWORD), EnumSet.of(Role.AUTHOR), true));
        AuthService service = new AuthService(repository(), hasher);

        // "race" passes the lookup and is refused by the unique key, as a second simultaneous sign-up would be.
        for (String name : List.of("taken", "race")) {
            BusinessRuleException problem = assertThrows(BusinessRuleException.class,
                    () -> service.register(name, PASSWORD.toCharArray()));
            assertTrue(problem.getMessage().contains("已经被用了"));
        }
        assertEquals(1, users.size());
    }

    @Test
    void anyOtherDatabaseFailureIsNotMistakenForATakenName() {
        AuthService service = new AuthService(repository(), hasher);

        DataAccessException failure = assertThrows(DataAccessException.class,
                () -> service.register("outage", PASSWORD.toCharArray()));

        assertTrue(failure.getMessage().contains("create user"));
    }

    /** A database in memory. Creating "race" or "outage" fails the way MySQL would during a second sign-up with the
     * same name, or while it cannot be reached. */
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
                if (username.equals("race")) {
                    throw new DataAccessException("Database operation failed: create user",
                            new SQLException("Duplicate entry 'race' for key 'uq_users_username'"));
                }
                if (username.equals("outage")) {
                    throw new DataAccessException("Database operation failed: create user",
                            new SQLException("Communications link failure"));
                }
                User user = new User(users.size() + 100L, username, passwordHash, EnumSet.of(role), true);
                users.put(username, user);
                return user;
            }
        };
    }
}
