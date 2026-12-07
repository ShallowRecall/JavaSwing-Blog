package com.zyproject.service;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.EmailVerificationRepository;
import com.zyproject.repository.UserRepository;
import com.zyproject.security.Secrets;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The link of a letter: how long it works, that it works once, and that only its digest is kept. */
class EmailVerificationTest {
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");
    private static final Instant A_DAY_LATER = MONDAY.plus(EmailVerification.LIFETIME);

    private final Accounts users = new Accounts();
    private final Links links = new Links(users);
    private Instant now = MONDAY;
    private final EmailVerification confirmations = new EmailVerification(links, users, () -> now);
    private final User reader = users.create("reader", "hash", Role.READER, "reader@example.org");

    @Test
    void aLinkIsASecretKeptAsADigestThatRunsOutADayLater() {
        String token = confirmations.issueFor(reader);

        assertEquals(43, token.length());
        assertTrue(Secrets.looksRight(token));
        // Whole seconds, which is all the database keeps.
        assertEquals(Map.of(Secrets.hash(token), new Links.Pending(reader.id(), A_DAY_LATER)), links.rows);
        assertFalse(links.rows.containsKey(token));
        assertNotEquals(token, Secrets.hash(token));
        assertNotEquals(token, confirmations.issueFor(users.create("another", "hash", Role.READER, "b@example.org")));
    }

    @Test
    void openingTheLinkConfirmsTheAddressOnce() {
        String token = confirmations.issueFor(reader);

        User confirmed = confirmations.confirm(token).orElseThrow();

        assertEquals(reader.id(), confirmed.id());
        assertEquals(now, confirmed.emailVerifiedAt());
        assertFalse(confirmed.awaitingConfirmation());
        assertTrue(links.rows.isEmpty());
        assertTrue(confirmations.confirm(token).isEmpty());
    }

    @Test
    void aLinkStopsWorkingADayAfterItWasSent() {
        String token = confirmations.issueFor(reader);
        now = MONDAY.plus(EmailVerification.LIFETIME).minusSeconds(1);

        assertTrue(confirmations.confirm(token).isPresent());

        // Another letter sent on Monday itself runs out exactly a day later, and not one second more.
        now = MONDAY;
        User nextAccount = users.create("late", "hash", Role.READER, "late@example.org");
        String next = confirmations.issueFor(nextAccount);
        now = A_DAY_LATER;
        assertTrue(confirmations.confirm(next).isEmpty());
        assertNull(users.confirmed.get(nextAccount.id()));
    }

    @Test
    void aNewLetterMakesTheLinkOfTheOldOneUseless() {
        String first = confirmations.issueFor(reader);

        String second = confirmations.issueFor(reader);

        assertNotEquals(first, second);
        assertFalse(links.rows.containsKey(Secrets.hash(first)));
        assertTrue(confirmations.confirm(first).isEmpty());
        assertTrue(confirmations.confirm(second).isPresent());
    }

    @Test
    void anythingButATokenThatWasMadeHereConfirmsNothing() {
        String token = confirmations.issueFor(reader);

        assertTrue(confirmations.confirm("not-a-token").isEmpty());
        assertTrue(confirmations.confirm(token.substring(1)).isEmpty());
        assertTrue(confirmations.confirm(token + "a").isEmpty());
        assertTrue(confirmations.confirm(null).isEmpty());
        assertTrue(confirmations.confirm(Secrets.fresh()).isEmpty());
        assertTrue(users.confirmed.isEmpty());
    }

    @Test
    void linksThatRanOutAreSweptUpWhenANewOneIsMade() {
        String token = confirmations.issueFor(reader);
        now = A_DAY_LATER;
        User another = users.create("another", "hash", Role.READER, "another@example.org");

        confirmations.issueFor(another);

        assertFalse(links.rows.containsKey(Secrets.hash(token)));
        assertEquals(1, links.rows.size());
    }

    @Test
    void lookingALinkUpLeavesItGoodForTheOneWhoOpensIt() {
        String token = confirmations.issueFor(reader);

        // Asked about as often as a mail program may look at it, and nothing is changed.
        assertEquals(Optional.of(reader), confirmations.peek(token));
        assertEquals(Optional.of(reader), confirmations.peek(token));
        assertTrue(users.confirmed.isEmpty());

        assertTrue(confirmations.confirm(token).isPresent());

        assertTrue(confirmations.peek(token).isEmpty());
    }

    @Test
    void aLinkThatWouldConfirmNothingBelongsToNoAccount() {
        String token = confirmations.issueFor(reader);
        now = A_DAY_LATER;

        assertTrue(confirmations.peek(token).isEmpty());
        assertTrue(confirmations.peek("not-a-token").isEmpty());
        assertTrue(confirmations.peek(null).isEmpty());
        assertTrue(confirmations.peek(Secrets.fresh()).isEmpty());

        users.disabled.put(reader.id(), true);
        assertTrue(confirmations.peek(confirmations.issueFor(reader)).isEmpty());
    }

    @Test
    void theLinkOfADisabledAccountSignsNobodyIn() {
        String token = confirmations.issueFor(reader);
        users.disabled.put(reader.id(), true);

        assertTrue(confirmations.confirm(token).isEmpty());
    }

    @Test
    void noTwoTokensAreAlike() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            seen.add(confirmations.issueFor(reader));
        }
        assertEquals(200, seen.size());
    }

    /** Accounts in memory: what {@link EmailVerification} needs to find one behind a link. */
    private static final class Accounts implements UserRepository {
        final Map<Long, User> rows = new LinkedHashMap<>();
        final Map<Long, Instant> confirmed = new HashMap<>();
        final Map<Long, Boolean> disabled = new HashMap<>();

        @Override
        public User create(String username, String passwordHash, Role role, String email) {
            User user = new User(rows.size() + 1L, username, passwordHash, Set.of(role), true, email, null);
            rows.put(user.id(), user);
            return user;
        }

        /** Marks the address of the account confirmed, as the database does when a link is opened. */
        void confirm(long id, Instant at) {
            confirmed.put(id, at);
        }

        @Override
        public Optional<User> findByUsername(String username) {
            return rows.values().stream().filter(user -> user.username().equalsIgnoreCase(username)).findFirst();
        }

        @Override
        public Optional<User> findById(long id) {
            User user = rows.get(id);
            return user == null ? Optional.empty() : Optional.of(new User(user.id(), user.username(),
                    user.passwordHash(), user.roles(), !disabled.getOrDefault(id, false), user.email(),
                    confirmed.get(id)));
        }

        @Override
        public User create(String username, String passwordHash, Role role) {
            return create(username, passwordHash, role, null);
        }
    }

    /** Links in memory, each under the digest of its token, with the time it stops working. */
    private static final class Links implements EmailVerificationRepository {
        record Pending(long userId, Instant until) {
        }

        final Map<String, Pending> rows = new HashMap<>();
        private final Accounts accounts;

        Links(Accounts accounts) {
            this.accounts = accounts;
        }

        @Override
        public void replace(String tokenHash, long userId, Instant expiresAt) {
            rows.values().removeIf(pending -> pending.userId() == userId);
            rows.put(tokenHash, new Pending(userId, expiresAt));
        }

        @Override
        public Optional<Long> owner(String tokenHash, Instant now) {
            Pending pending = rows.get(tokenHash);
            return pending == null || !now.isBefore(pending.until()) ? Optional.empty()
                    : Optional.of(pending.userId());
        }

        @Override
        public Optional<Long> confirm(String tokenHash, Instant confirmedAt) {
            Pending pending = rows.get(tokenHash);
            if (pending == null || !confirmedAt.isBefore(pending.until())) {
                rows.remove(tokenHash);
                return Optional.empty();
            }
            rows.remove(tokenHash);
            // The account is told in the same step, as the database is.
            accounts.confirm(pending.userId(), confirmedAt);
            return Optional.of(pending.userId());
        }

        @Override
        public void deleteExpired(Instant now) {
            rows.values().removeIf(pending -> !now.isBefore(pending.until()));
        }
    }
}
