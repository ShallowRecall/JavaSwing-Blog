package com.zyproject.security;

import org.mindrot.jbcrypt.BCrypt;

public final class PasswordHasher {
    private final int cost;

    public PasswordHasher() {
        this(12);
    }

    public PasswordHasher(int cost) {
        if (cost < 4 || cost > 16) {
            throw new IllegalArgumentException("BCrypt cost must be between 4 and 16");
        }
        this.cost = cost;
    }

    public String hash(char[] password) {
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("password is required");
        }
        return BCrypt.hashpw(new String(password), BCrypt.gensalt(cost));
    }

    public String hash(String password) {
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("password is required");
        }
        return BCrypt.hashpw(password, BCrypt.gensalt(cost));
    }

    public boolean verify(char[] password, String hash) {
        if (password == null || hash == null || hash.isBlank()) {
            return false;
        }
        try {
            return BCrypt.checkpw(new String(password), hash);
        } catch (IllegalArgumentException malformedHash) {
            return false;
        }
    }

    public boolean verify(String password, String hash) {
        if (password == null || hash == null || hash.isBlank()) {
            return false;
        }
        try {
            return BCrypt.checkpw(password, hash);
        } catch (IllegalArgumentException malformedHash) {
            return false;
        }
    }
}
