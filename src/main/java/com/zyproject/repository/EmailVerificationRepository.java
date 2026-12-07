package com.zyproject.repository;

import java.time.Instant;
import java.util.Optional;

/** The links mailed to confirm the address of an account, each kept under the hash of its token. */
public interface EmailVerificationRepository {
    /**
     * Keeps the token for the account in place of any it had, so that the newest letter is the one that works.
     * expiresAt is when it stops working.
     */
    void replace(String tokenHash, long userId, Instant expiresAt);

    /**
     * The account behind the token when the token has not run out, changing nothing. It lets a page offer to
     * confirm the address without using the token up: a mail program that looks at a link before its reader
     * opens it must leave the link good.
     */
    Optional<Long> owner(String tokenHash, Instant now);

    /**
     * The account whose token it is, when the token has not run out. The address of that account is marked
     * confirmed at the given time and the token is taken away, in one step, so that a token works exactly once
     * however many times it is sent.
     */
    Optional<Long> confirm(String tokenHash, Instant confirmedAt);

    /** Takes away every token that has run out. */
    void deleteExpired(Instant now);
}
