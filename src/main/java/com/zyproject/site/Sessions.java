package com.zyproject.site;

import com.zyproject.domain.User;
import com.zyproject.repository.SessionRepository;
import com.zyproject.repository.SessionRepository.Entry;
import com.zyproject.service.AuthService;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Who is signed in. A session is kept in the database for seven days under the hash of its token, so a restart
 * keeps everybody signed in and a copy of the database signs nobody in; its token sits in a cookie that no
 * script can read. Each session holds a second secret that every form of a signed-in visitor repeats, so that
 * no other site can make their browser post one here.
 */
public final class Sessions {
    /** The cookie that carries a session's token. */
    static final String COOKIE = "blog_session";
    private static final Duration LIFETIME = Duration.ofDays(7);

    /** A signed-in visitor: their account as it is now, and the secret their forms repeat. */
    record Session(String token, User user, String csrf) {
    }

    private final AuthService accounts;
    private final SessionRepository sessions;
    private final Supplier<Instant> clock;

    public Sessions(AuthService accounts, SessionRepository sessions) {
        this(accounts, sessions, Instant::now);
    }

    Sessions(AuthService accounts, SessionRepository sessions, Supplier<Instant> clock) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.clock = clock;
    }

    /** Opens a session for the account and returns the token to put in the cookie. */
    String start(User user) {
        Instant now = clock.get();
        sessions.deleteExpired(now);
        String token = Tokens.fresh();
        sessions.save(Tokens.hash(token), new Entry(user.id(), Tokens.fresh(), now.plus(LIFETIME)));
        return token;
    }

    /** The session behind a token, while it has not run out and its account may still sign in. */
    Optional<Session> get(String token) {
        // Most visitors bring no token, and a stranger must not cost a query.
        if (!Tokens.looksRight(token)) {
            return Optional.empty();
        }
        String hash = Tokens.hash(token);
        Optional<Entry> entry = sessions.find(hash);
        if (entry.isEmpty()) {
            return Optional.empty();
        }
        Entry found = entry.orElseThrow();
        Optional<User> user = clock.get().isBefore(found.until()) ? accounts.account(found.userId()) : Optional.empty();
        if (user.isEmpty()) {
            sessions.delete(hash);
            return Optional.empty();
        }
        return Optional.of(new Session(token, user.orElseThrow(), found.csrf()));
    }

    void end(String token) {
        if (Tokens.looksRight(token)) {
            sessions.delete(Tokens.hash(token));
        }
    }
}
