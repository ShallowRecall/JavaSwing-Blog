package com.zyproject.repository;

import java.time.Instant;
import java.util.Optional;

public interface SessionRepository {
    /** What is kept of a session: the account it signs in, the secret its forms repeat, and when it runs out. */
    record Entry(long userId, String csrf, Instant until) {
    }

    /** Keeps a session under the hash of its token; the token itself is never kept. */
    void save(String tokenHash, Entry entry);

    Optional<Entry> find(String tokenHash);

    /** Takes the session away. Says whether there was one. */
    boolean delete(String tokenHash);

    /** Takes away every session that has run out. */
    void deleteExpired(Instant now);
}
