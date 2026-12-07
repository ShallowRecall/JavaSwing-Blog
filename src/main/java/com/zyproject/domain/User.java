package com.zyproject.domain;

import java.time.Instant;
import java.util.Set;

/**
 * An account. email is the address an account made while sign-up asked for one was given, and emailVerifiedAt
 * when its owner opened the link mailed to it; both are null for an account made without an address.
 */
public record User(long id, String username, String passwordHash, Set<Role> roles, boolean enabled, String email,
                   Instant emailVerifiedAt) {
    public User {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username is required");
        }
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    /** An account made without an address, which needs no confirmation. */
    public User(long id, String username, String passwordHash, Set<Role> roles, boolean enabled) {
        this(id, username, passwordHash, roles, enabled, null, null);
    }

    /** Whether the address was given and its link has not been opened yet, which keeps the account from signing in. */
    public boolean awaitingConfirmation() {
        return email != null && emailVerifiedAt == null;
    }

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }
}
