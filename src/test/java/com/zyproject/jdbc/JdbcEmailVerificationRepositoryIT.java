package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.DataAccessException;
import com.zyproject.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The links that confirm an address over MySQL: kept under a digest, good for a day, and good once. */
@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcEmailVerificationRepositoryIT {
    private static final Instant MONDAY = Instant.parse("2026-12-07T08:00:00Z");
    private static final Instant A_DAY_LATER = MONDAY.plus(Duration.ofHours(24));
    /** The hash of a token takes as many characters as the column holds. */
    private static final int HASH_LENGTH = 64;

    private final DataSource dataSource = TestDatabase.dataSource();
    private final JdbcEmailVerificationRepository links = new JdbcEmailVerificationRepository(dataSource);
    private final UserRepository users = new JdbcUserRepository(dataSource);

    @Test
    void anAccountKeepsTheAddressAsItWasTypedAndIsFoundByItInAnyCase() {
        String address = "Reader-" + UUID.randomUUID() + "@Example.org";
        User reader = users.create("mail-" + UUID.randomUUID(), "hash", Role.READER, address);

        assertEquals(address, reader.email());
        assertNull(reader.emailVerifiedAt());
        assertTrue(reader.awaitingConfirmation());
        assertEquals(Optional.of(reader), users.findByEmail(address.toUpperCase()));
        assertEquals(Optional.of(reader), users.findByEmail(address.toLowerCase(Locale.ROOT)));
        assertTrue(users.findByUsername(reader.username()).orElseThrow().awaitingConfirmation());
    }

    @Test
    void anAddressBelongsToOneAccount() {
        String address = "one-" + UUID.randomUUID() + "@example.org";
        users.create("mail-" + UUID.randomUUID(), "hash", Role.READER, address);

        DataAccessException refused = assertThrows(DataAccessException.class,
                () -> users.create("mail-" + UUID.randomUUID(), "hash", Role.READER, address.toUpperCase()));

        assertTrue(refused.getMessage().contains("create user"));
        assertTrue(String.valueOf(refused.getCause().getMessage()).contains("uq_users_email"));
    }

    @Test
    void aLinkIsKeptOncePerAccountAndFindsItWhileItHasNotRunOut() throws SQLException {
        User reader = account();
        String hash = freshHash();

        assertTrue(links.owner(hash, MONDAY).isEmpty());

        links.replace(hash, reader.id(), A_DAY_LATER);

        assertEquals(HASH_LENGTH, hash.length());
        assertEquals(Optional.of(reader.id()), links.owner(hash, MONDAY));
        assertEquals(Optional.of(reader.id()), links.owner(hash, A_DAY_LATER.minusSeconds(1)));
        // Nothing is changed by asking.
        assertNull(users.findById(reader.id()).orElseThrow().emailVerifiedAt());
        assertEquals(1, tokensKeptFor(reader));

        // A new letter takes the place of the old one.
        String next = freshHash();
        links.replace(next, reader.id(), A_DAY_LATER.plusSeconds(3600));

        assertTrue(links.owner(hash, MONDAY).isEmpty());
        assertEquals(Optional.of(reader.id()), links.owner(next, MONDAY));
        assertEquals(1, tokensKeptFor(reader));
    }

    @Test
    void aLinkThatHasRunOutFindsAndConfirmsNothing() {
        User reader = account();
        String hash = freshHash();
        links.replace(hash, reader.id(), MONDAY.plusSeconds(60));

        assertTrue(links.owner(hash, MONDAY.plusSeconds(60)).isEmpty(), "it runs out now");
        assertTrue(links.confirm(hash, MONDAY.plusSeconds(60)).isEmpty());
        assertTrue(users.findById(reader.id()).orElseThrow().awaitingConfirmation());
    }

    @Test
    void openingALinkConfirmsTheAddressOnceAndKeepsTheMoment() throws SQLException {
        User reader = account();
        String hash = freshHash();
        links.replace(hash, reader.id(), A_DAY_LATER);

        assertEquals(Optional.of(reader.id()), links.confirm(hash, MONDAY.plusSeconds(60)));

        // The database keeps whole seconds, and the time comes back as it was given.
        assertEquals(MONDAY.plusSeconds(60), users.findById(reader.id()).orElseThrow().emailVerifiedAt());
        assertFalse(users.findById(reader.id()).orElseThrow().awaitingConfirmation());
        assertTrue(links.confirm(hash, MONDAY.plusSeconds(61)).isEmpty());
        assertTrue(links.owner(hash, MONDAY).isEmpty());
        assertEquals(0, tokensKeptFor(reader));
    }

    @Test
    void theSameLinkSentTwiceConfirmsOnce() throws Exception {
        for (int round = 0; round < 5; round++) {
            User reader = account();
            String hash = freshHash();
            links.replace(hash, reader.id(), A_DAY_LATER);
            CyclicBarrier together = new CyclicBarrier(2);

            List<Optional<Long>> answers = race(() -> links.confirm(hash, MONDAY), () -> links.confirm(hash, MONDAY),
                    together);

            assertEquals(1, answers.stream().filter(Optional::isPresent).count(), "round " + round + answers);
            assertEquals(MONDAY, users.findById(reader.id()).orElseThrow().emailVerifiedAt());
            assertEquals(0, tokensKeptFor(reader));
        }
    }

    @Test
    void onlyTheLinksThatHaveRunOutAreForgotten() throws SQLException {
        User kept = account();
        User runOut = account();
        User justNow = account();
        String running = freshHash();
        links.replace(running, kept.id(), MONDAY.plusSeconds(60));
        links.replace(freshHash(), runOut.id(), MONDAY.minusSeconds(60));
        links.replace(freshHash(), justNow.id(), MONDAY);

        links.deleteExpired(MONDAY);

        assertEquals(Optional.of(kept.id()), links.owner(running, MONDAY));
        assertEquals(1, tokensKeptFor(kept));
        assertEquals(0, tokensKeptFor(runOut));
        // The database keeps whole seconds, so a link that runs out now has run out.
        assertEquals(0, tokensKeptFor(justNow));
    }

    @Test
    void aLinkLeavesWhenItsAccountIsDeleted() throws SQLException {
        User reader = account();
        String hash = freshHash();
        links.replace(hash, reader.id(), A_DAY_LATER);

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("delete from users where id=?")) {
            statement.setLong(1, reader.id());
            statement.executeUpdate();
        }

        assertTrue(links.owner(hash, MONDAY).isEmpty());
        assertEquals(0, tokensKeptFor(reader));
    }

    /** An account with an address, waiting for the letter that confirms it. */
    private User account() {
        return users.create("mail-" + UUID.randomUUID(), "hash", Role.READER,
                "reader-" + UUID.randomUUID() + "@example.org");
    }

    /** A hash looks like the digest of a token: 64 characters of lower-case hex. */
    private static String freshHash() {
        return UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
    }

    private int tokensKeptFor(User reader) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "select count(*) from email_tokens where user_id=?")) {
            statement.setLong(1, reader.id());
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Runs two calls at the same moment on two threads, as two requests with one link would arrive. */
    private static <T> List<T> race(Callable<T> first, Callable<T> second, CyclicBarrier together) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<T> left = pool.submit(() -> {
                together.await();
                return first.call();
            });
            Future<T> right = pool.submit(() -> {
                together.await();
                return second.call();
            });
            return List.of(left.get(), right.get());
        } finally {
            pool.shutdownNow();
        }
    }
}
