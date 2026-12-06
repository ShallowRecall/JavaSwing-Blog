package com.zyproject.service;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.security.PasswordHasher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.EnumSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class AuthServiceIT {
    private final AuthService auth = new AuthService(TestDatabase.users(), new PasswordHasher(4));

    @Test
    void loginReturnsTheStoredUserWhenThePasswordMatches() {
        User registered = TestDatabase.newUser(Role.AUTHOR);

        User loggedIn = auth.login(registered.username(), TestDatabase.PASSWORD).orElseThrow();

        assertEquals(registered, loggedIn);
        assertEquals(EnumSet.of(Role.AUTHOR), loggedIn.roles());
        assertEquals(registered,
                auth.login(registered.username(), TestDatabase.PASSWORD.toCharArray()).orElseThrow());
    }

    @Test
    void wrongPasswordOrUnknownUserIsRejected() {
        User registered = TestDatabase.newUser(Role.READER);

        assertTrue(auth.login(registered.username(), "wrong-password").isEmpty());
        assertTrue(auth.login("nobody-" + UUID.randomUUID(), TestDatabase.PASSWORD).isEmpty());
    }
}
