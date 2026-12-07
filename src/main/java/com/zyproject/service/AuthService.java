package com.zyproject.service;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.PasswordHasher;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public final class AuthService {
    private static final Pattern READER_NAME = Pattern.compile("\\p{L}[\\p{L}\\p{N}._-]{1,31}");
    private static final int PASSWORD_MINIMUM = 8;
    /** BCrypt reads no more than 72 bytes, so a longer password would be cut without the person knowing. */
    private static final int PASSWORD_MAX_BYTES = 72;

    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    /** Checked when a name is unknown, so that an unknown name takes as long as a wrong password. */
    private final String hashOfNobody;

    public AuthService(UserRepository users, PasswordHasher passwordHasher) {
        this.users = users;
        this.passwordHasher = passwordHasher;
        hashOfNobody = passwordHasher.hash(UUID.randomUUID().toString());
    }

    /** The account the name and password belong to, or nothing when they do not belong to one that may sign in. */
    public Optional<User> login(String username, char[] password) {
        if (username == null || username.isBlank() || password == null || password.length == 0) {
            return Optional.empty();
        }
        Optional<User> found = users.findByUsername(username.trim());
        // An unknown name is checked against a hash of a password nobody chose, so that a wrong name takes as
        // long as a wrong password and the time taken says nothing about which names have accounts.
        boolean correct = passwordHasher.verify(password, found.map(User::passwordHash).orElse(hashOfNobody));
        return correct ? found.filter(User::enabled) : Optional.empty();
    }

    public Optional<User> login(String username, String password) {
        return login(username, password == null ? null : password.toCharArray());
    }

    /** The account of a visitor who signed in earlier, as it is now: empty once it is disabled or gone. */
    public Optional<User> account(long id) {
        return users.findById(id).filter(User::enabled);
    }

    /**
     * Creates the account a visitor signs up with: a reader, who can comment and like. Writing and reviewing need a
     * role that only an administrator gives. Says what is wrong with what was typed, and when the name is taken.
     */
    public User register(String username, char[] password) {
        String name = username == null ? "" : username.strip();
        char[] secret = password == null ? new char[0] : password;
        if (!READER_NAME.matcher(name).matches()) {
            throw new BusinessRuleException("用户名要用 2 到 32 个字：以字母或汉字开头，后面可以跟字母、数字、汉字、点、"
                    + "下划线或短横线。");
        }
        if (secret.length < PASSWORD_MINIMUM || secret.length > PASSWORD_MAX_BYTES
                || bytes(secret) > PASSWORD_MAX_BYTES) {
            throw new BusinessRuleException("密码至少 8 位，总共不能超过 72 字节（一个汉字占 3 字节）。");
        }
        if (users.findByUsername(name).isPresent()) {
            throw new BusinessRuleException("这个用户名已经被用了，换一个试试。");
        }
        try {
            return users.create(name, passwordHasher.hash(secret), Role.READER);
        } catch (DataAccessException failure) {
            // Two sign-ups with the same name can pass the lookup above together; the database refuses the second.
            throw nameTaken(failure) ? new BusinessRuleException("这个用户名已经被用了，换一个试试。") : failure;
        }
    }

    /** How many bytes the password takes in UTF-8, which is how BCrypt counts its 72. */
    private static int bytes(char[] text) {
        int total = 0;
        for (int i = 0; i < text.length; i++) {
            char c = text[i];
            total += c < 0x80 ? 1 : c < 0x800 ? 2 : Character.isHighSurrogate(c) && i + 1 < text.length ? 4 : 3;
            if (Character.isHighSurrogate(c) && i + 1 < text.length) {
                i++;
            }
        }
        return total;
    }

    /** Whether the failure is the database refusing a second account with the same name. */
    private static boolean nameTaken(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains("Duplicate entry") && message.contains("uq_users_username")) {
                return true;
            }
        }
        return false;
    }
}
