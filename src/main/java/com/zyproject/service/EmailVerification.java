package com.zyproject.service;

import com.zyproject.domain.User;
import com.zyproject.repository.EmailVerificationRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.Secrets;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The link that confirms the address of an account, which an account made with an address needs before it can
 * sign in. Its token is a secret nobody can guess, works for a day and only once, and is kept as a digest alone,
 * so a copy of the database confirms nothing.
 */
public final class EmailVerification {
    /** How long the link in a letter works, from the moment the letter is sent. */
    static final Duration LIFETIME = Duration.ofHours(24);

    private final EmailVerificationRepository tokens;
    private final UserRepository users;
    private final Supplier<Instant> clock;

    public EmailVerification(EmailVerificationRepository tokens, UserRepository users) {
        this(tokens, users, Instant::now);
    }

    public EmailVerification(EmailVerificationRepository tokens, UserRepository users, Supplier<Instant> clock) {
        this.tokens = tokens;
        this.users = users;
        this.clock = clock;
    }

    /** A fresh token for the account, which works until a day has passed; any the account had stops working. */
    public String issueFor(User account) {
        Instant now = now();
        // Letters that were never opened leave their tokens behind, so those that ran out are swept up here.
        tokens.deleteExpired(now);
        String token = Secrets.fresh();
        tokens.replace(Secrets.hash(token), account.id(), now.plus(LIFETIME));
        return token;
    }

    /**
     * The account a token that is still good belongs to, changing nothing: the token can then be confirmed
     * afterwards. Nothing for a token that is unknown or has run out, or for an account that cannot sign in.
     */
    public Optional<User> peek(String token) {
        if (!Secrets.looksRight(token)) {
            return Optional.empty();
        }
        return tokens.owner(Secrets.hash(token), now()).flatMap(users::findById).filter(User::enabled);
    }

    /** The account whose address the token confirmed, or nothing when the token is unknown or has run out. */
    public Optional<User> confirm(String token) {
        if (!Secrets.looksRight(token)) {
            return Optional.empty();
        }
        return tokens.confirm(Secrets.hash(token), now()).flatMap(users::findById).filter(User::enabled);
    }

    /** Whole seconds, because that is all the database keeps: a time it stores reads back as the same moment. */
    private Instant now() {
        return clock.get().truncatedTo(ChronoUnit.SECONDS);
    }
}
