package com.zyproject.domain;

import java.util.Set;

public record User(long id, String username, String passwordHash, Set<Role> roles, boolean enabled) {
    public User {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username is required");
        }
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }
}
