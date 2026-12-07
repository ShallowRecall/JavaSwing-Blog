package com.zyproject.site;

import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.repository.SessionRepository.Entry;
import com.zyproject.security.PasswordHasher;
import com.zyproject.service.AuthService;
import org.junit.jupiter.api.Test;

import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionsTest {
    private static final Instant MONDAY = Instant.parse("2021-01-04T00:00:00Z");

    private final SiteFakes.Users users = new SiteFakes.Users();
    private final SiteFakes.Sessions rows = new SiteFakes.Sessions();
    private final AtomicReference<Instant> now = new AtomicReference<>(MONDAY);
    private final AuthService accounts = new AuthService(users, new PasswordHasher(4));
    private final User reader = users.create("reader", "a-hash", Role.READER);
    private final Sessions sessions = new Sessions(accounts, rows, now::get);

    @Test
    void theStoreKeepsTheDigestOfATokenAndNeverTheToken() throws Exception {
        String token = sessions.start(reader);

        assertEquals(Set.of(digest(token)), rows.rows.keySet());
        assertFalse(rows.rows.toString().contains(token));
    }

    @Test
    void aSessionIsKnownToWhoeverReadsTheSameStore() {
        String token = sessions.start(reader);

        Sessions afterARestart = new Sessions(accounts, rows, now::get);
        Sessions.Session session = afterARestart.get(token).orElseThrow();

        assertEquals("reader", session.user().username());
        assertEquals(token, session.token());
        assertTrue(Tokens.looksRight(session.csrf()), "the forms repeat a second secret");
    }

    @Test
    void aSessionLastsSevenDays() {
        String token = sessions.start(reader);

        now.set(MONDAY.plus(Duration.ofDays(7)).minusSeconds(1));
        assertTrue(sessions.get(token).isPresent());
        now.set(MONDAY.plus(Duration.ofDays(7)));
        assertTrue(sessions.get(token).isEmpty());
    }

    @Test
    void aSessionEndsWhenItsAccountIsStoppedAndStaysEnded() {
        String token = sessions.start(reader);

        users.setEnabled("reader", false);
        assertTrue(sessions.get(token).isEmpty());
        // Once it has been dropped it stays dropped, even if the account is allowed back in.
        users.setEnabled("reader", true);
        assertTrue(sessions.get(token).isEmpty());
        assertTrue(rows.rows.isEmpty());
    }

    @Test
    void startingASessionTakesAwayTheSessionsThatHaveRunOut() {
        rows.save("run out", new Entry(reader.id(), "csrf", MONDAY));
        rows.save("running", new Entry(reader.id(), "csrf", MONDAY.plusSeconds(1)));

        sessions.start(reader);

        assertFalse(rows.rows.containsKey("run out"));
        assertTrue(rows.rows.containsKey("running"));
    }

    @Test
    void aCookieWithoutTheShapeOfATokenIsRefusedWithoutALookup() {
        // The store holds something under that name, and it still must not be handed out.
        rows.save("not a token", new Entry(reader.id(), "csrf", MONDAY.plusSeconds(60)));

        assertTrue(sessions.get("not a token").isEmpty());
        assertTrue(sessions.get(null).isEmpty());
    }

    @Test
    void endingASessionTakesItAway() {
        String token = sessions.start(reader);

        sessions.end(token);

        assertTrue(sessions.get(token).isEmpty());
        assertTrue(rows.rows.isEmpty());
    }

    /** The digest, worked out here the way the standard describes it rather than the way the site does. */
    private static String digest(String token) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(UTF_8)));
    }
}
