package com.zyproject.service;

import com.zyproject.domain.User;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;

import java.util.Optional;

public final class AuthService {
    private final UserRepository users;
    private final PasswordHasher passwordHasher;

    public AuthService(UserRepository users, PasswordHasher passwordHasher) {
        this.users = users;
        this.passwordHasher = passwordHasher;
    }

    public Optional<User> login(String username, char[] password) {
        if (username == null || username.isBlank() || password == null || password.length == 0) {
            return Optional.empty();
        }
        return users.findByUsername(username.trim())
                .filter(User::enabled)
                .filter(user -> passwordHasher.verify(password, user.passwordHash()));
    }

    public Optional<User> login(String username, String password) {
        return login(username, password == null ? null : password.toCharArray());
    }
}
