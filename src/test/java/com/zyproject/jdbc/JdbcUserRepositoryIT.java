package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.EnumSet;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcUserRepositoryIT {
    private final UserRepository users = TestDatabase.users();

    @Test
    void createdUserIsFoundByUsernameAndByIdWithItsRole() {
        for (Role role : Role.values()) {
            String username = "jdbc-user-" + role.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID();

            User created = users.create(username, "bcrypt-hash", role);

            assertTrue(created.id() > 0, role.name());
            assertEquals(username, created.username(), role.name());
            assertEquals("bcrypt-hash", created.passwordHash(), role.name());
            assertTrue(created.enabled(), role.name());
            assertEquals(EnumSet.of(role), created.roles(), role.name());
            assertEquals(created, users.findByUsername(username).orElseThrow(), role.name());
            assertEquals(created, users.findById(created.id()).orElseThrow(), role.name());
        }
    }

    @Test
    void duplicateUsernameIsRejectedAndLeavesTheOriginalUserUntouched() {
        String username = "jdbc-duplicate-" + UUID.randomUUID();
        User original = users.create(username, "first-hash", Role.READER);

        DataAccessException failure = assertThrows(DataAccessException.class,
                () -> users.create(username, "second-hash", Role.ADMIN));

        assertNotNull(failure.getCause());
        assertEquals(original, users.findByUsername(username).orElseThrow());
    }

    @Test
    void unknownUserIsNotFound() {
        assertTrue(users.findByUsername("jdbc-nobody-" + UUID.randomUUID()).isEmpty());
        assertTrue(users.findById(-1L).isEmpty());
    }
}
