package com.zyproject.service;

import com.zyproject.domain.EmailAddress;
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
    private static final String NAME_TAKEN = "这个用户名已经被用了，换一个试试。";
    private static final String ADDRESS_TAKEN = "这个邮箱已经注册过账号了。";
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

    /**
     * The account the name and password belong to, or nothing when they do not belong to one that may sign in,
     * which an account is not until the link mailed to its address has been opened.
     */
    public Optional<User> login(String username, char[] password) {
        return authenticate(username, password).filter(user -> !user.awaitingConfirmation());
    }

    /**
     * The account the name and password belong to, also while it waits for its address to be confirmed, which
     * the site explains rather than calling the password wrong. Nothing when they belong to no account there is.
     */
    public Optional<User> authenticate(String username, char[] password) {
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

    public Optional<User> authenticate(String username, String password) {
        return authenticate(username, password == null ? null : password.toCharArray());
    }

    /**
     * The account that was given the address while it still waits for its confirmation, which is the one a
     * letter is sent to when it is asked for again. Nothing for any other address.
     */
    public Optional<User> waitingForConfirmation(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return users.findByEmail(email.strip()).filter(user -> user.enabled() && user.awaitingConfirmation());
    }

    /** The account of a visitor who signed in earlier, as it is now: empty once it is disabled or gone. */
    public Optional<User> account(long id) {
        return users.findById(id).filter(User::enabled);
    }

    /** The account of a visitor who signs up without giving an address, which then needs no confirmation. */
    public User register(String username, char[] password) {
        String name = username == null ? "" : username.strip();
        check(name, password);
        // Hashed before anything is looked up, so that a name that is taken takes as long as one that is free,
        // and the time taken says nothing about which names have accounts.
        String hash = passwordHasher.hash(password);
        if (users.findByUsername(name).isPresent()) {
            throw new BusinessRuleException(NAME_TAKEN);
        }
        try {
            return users.create(name, hash, Role.READER);
        } catch (DataAccessException failure) {
            // Two sign-ups with the same name can pass the lookup above together; the database refuses the second.
            if (nameTaken(failure)) {
                throw new BusinessRuleException(NAME_TAKEN);
            }
            throw failure;
        }
    }

    /**
     * Creates the account a visitor signs up with, a reader who can comment and like, and the address whose
     * confirmation the account needs before it signs in; see {@link EmailVerification}. Writing and reviewing
     * need a role that only an administrator gives. Says what is wrong with what was typed, and when the name
     * is taken; throws {@link AddressTakenException} when another account has the address. The address is kept
     * as it was typed.
     */
    public User register(String username, char[] password, String email) {
        String name = username == null ? "" : username.strip();
        String address = email == null ? "" : email.strip();
        check(name, password);
        // Without an address there is nothing to confirm, and the account would sign in without one.
        if (address.isEmpty()) {
            throw new BusinessRuleException("请填写邮箱地址，注册后要用它收确认邮件。");
        }
        if (!EmailAddress.isAddress(address)) {
            throw new BusinessRuleException("邮箱地址写得不对：应该是“名字@域名”的样子，最多 " + EmailAddress.LIMIT
                    + " 个字符。");
        }
        // Hashed before anything is looked up, so that a name or an address that is taken takes as long as one
        // that is free, and the time taken says nothing about which of them have accounts.
        String hash = passwordHasher.hash(password);
        if (users.findByUsername(name).isPresent()) {
            throw new BusinessRuleException(NAME_TAKEN);
        }
        if (users.findByEmail(address).isPresent()) {
            throw new AddressTakenException(ADDRESS_TAKEN);
        }
        try {
            return users.create(name, hash, Role.READER, address);
        } catch (DataAccessException failure) {
            // Two sign-ups with the same name or address can pass the lookups above together; the database
            // refuses the second.
            if (nameTaken(failure)) {
                throw new BusinessRuleException(NAME_TAKEN);
            }
            if (addressTaken(failure)) {
                throw new AddressTakenException(ADDRESS_TAKEN);
            }
            throw failure;
        }
    }

    /** That the name is one an account can have, and the password one it can be signed in with. */
    private static void check(String name, char[] password) {
        if (!READER_NAME.matcher(name).matches()) {
            throw new BusinessRuleException("用户名要用 2 到 32 个字：以字母或汉字开头，后面可以跟字母、数字、汉字、点、"
                    + "下划线或短横线。");
        }
        if (password == null || password.length < PASSWORD_MINIMUM || password.length > PASSWORD_MAX_BYTES
                || bytes(password) > PASSWORD_MAX_BYTES) {
            throw new BusinessRuleException("密码至少 8 位，总共不能超过 72 字节（一个汉字占 3 字节）。");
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

    /** Whether the failure is the database refusing a second account with the same address. */
    private static boolean addressTaken(Throwable failure) {
        return refusedBy(failure, "uq_users_email");
    }

    /** Whether the failure is the database refusing a second account with the same name. */
    private static boolean nameTaken(Throwable failure) {
        return refusedBy(failure, "uq_users_username");
    }

    /** Whether the database refused a value because the unique key with the name already has it. */
    private static boolean refusedBy(Throwable failure, String key) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains("Duplicate entry") && message.contains(key)) {
                return true;
            }
        }
        return false;
    }
}
