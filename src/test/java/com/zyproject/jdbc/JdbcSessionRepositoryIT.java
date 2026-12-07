package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Role;
import com.zyproject.repository.SessionRepository;
import com.zyproject.repository.SessionRepository.Entry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcSessionRepositoryIT {
    private static final Instant MONDAY = Instant.parse("2021-01-04T00:00:00Z");
    /** The hash of a token takes as many characters as the column holds. */
    private static final int HASH_LENGTH = 64;

    private final SessionRepository sessions = new JdbcSessionRepository(TestDatabase.dataSource());
    private final String hash = freshHash();

    @Test
    void aSessionIsFoundByTheHashOfItsToken() throws SQLException {
        long userId = TestDatabase.newUser(Role.READER).id();
        Entry saved = new Entry(userId, "secret-of-the-forms", MONDAY.plusSeconds(600));

        assertTrue(sessions.find(hash).isEmpty());

        sessions.save(hash, saved);

        assertEquals(Optional.of(saved), sessions.find(hash));
        assertTrue(sessions.find("other").isEmpty());
        assertEquals(userId, accountBehind(hash));
        assertEquals(HASH_LENGTH, hash.length());
    }

    @Test
    void endingASessionTakesItAwayOnce() {
        sessions.save(hash, new Entry(TestDatabase.newUser(Role.READER).id(), "csrf", MONDAY.plusSeconds(600)));

        assertTrue(sessions.delete(hash));
        assertFalse(sessions.delete(hash));
        assertTrue(sessions.find(hash).isEmpty());
    }

    @Test
    void aSessionLeavesWhenItsAccountIsDeleted() throws SQLException {
        long userId = TestDatabase.newUser(Role.READER).id();
        sessions.save(hash, new Entry(userId, "csrf", MONDAY.plusSeconds(600)));

        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement("delete from users where id=?")) {
            statement.setLong(1, userId);
            statement.executeUpdate();
        }

        assertTrue(sessions.find(hash).isEmpty());
    }

    @Test
    void onlyTheSessionsThatHaveRunOutAreForgotten() {
        String running = freshHash();
        String runOut = freshHash();
        String justNow = freshHash();
        long userId = TestDatabase.newUser(Role.READER).id();
        sessions.save(running, new Entry(userId, "a", MONDAY.plusSeconds(60)));
        sessions.save(runOut, new Entry(userId, "b", MONDAY.minusSeconds(60)));
        sessions.save(justNow, new Entry(userId, "c", MONDAY));

        sessions.deleteExpired(MONDAY);

        assertTrue(sessions.find(running).isPresent());
        assertTrue(sessions.find(runOut).isEmpty());
        assertTrue(sessions.find(justNow).isEmpty(), "a session that runs out now has run out");
    }

    /** A hash looks like the digest of a token: 64 characters of lower-case hex. */
    private static String freshHash() {
        return UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
    }

    private static long accountBehind(String hash) throws SQLException {
        try (Connection connection = TestDatabase.dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement("select user_id from site_sessions where token_hash=?")) {
            statement.setString(1, hash);
            try (ResultSet rs = statement.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
