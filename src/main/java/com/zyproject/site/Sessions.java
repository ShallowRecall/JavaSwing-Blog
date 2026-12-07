package com.zyproject.site;

import com.zyproject.domain.User;
import com.zyproject.service.AuthService;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Who is signed in. A session lives in the memory of this process for seven days, so a restart signs everybody
 * out; its token sits in a cookie that no script can read. Each session holds a second secret that every form
 * of a signed-in visitor repeats, so that no other site can make their browser post one here.
 */
public final class Sessions {
    /** The cookie that carries a session's token. */
    static final String COOKIE = "blog_session";
    private static final Duration LIFETIME = Duration.ofDays(7);

    /** A signed-in visitor: their account as it is now, and the secret their forms repeat. */
    record Session(String token, User user, String csrf) {
    }

    private record Entry(long userId, String csrf, Instant until) {
    }

    private final AuthService accounts;
    private final Supplier<Instant> clock;
    private final Map<String, Entry> live = new ConcurrentHashMap<>();

    public Sessions(AuthService accounts) {
        this(accounts, Instant::now);
    }

    Sessions(AuthService accounts, Supplier<Instant> clock) {
        this.accounts = accounts;
        this.clock = clock;
    }

    /** Opens a session for the account and returns the token to put in the cookie. */
    String start(User user) {
        Instant now = clock.get();
        live.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().until()));
        String token = Tokens.fresh();
        live.put(token, new Entry(user.id(), Tokens.fresh(), now.plus(LIFETIME)));
        return token;
    }

    /** The session behind a token, while it has not run out and its account may still sign in. */
    Optional<Session> get(String token) {
        Entry entry = token == null ? null : live.get(token);
        if (entry == null) {
            return Optional.empty();
        }
        Optional<User> user = clock.get().isBefore(entry.until()) ? accounts.account(entry.userId()) : Optional.empty();
        if (user.isEmpty()) {
            live.remove(token);
            return Optional.empty();
        }
        return Optional.of(new Session(token, user.orElseThrow(), entry.csrf()));
    }

    void end(String token) {
        if (token != null) {
            live.remove(token);
        }
    }
}
