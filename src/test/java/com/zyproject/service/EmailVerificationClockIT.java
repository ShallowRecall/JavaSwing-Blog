package com.zyproject.service;

import com.zyproject.TestDatabase;
import com.zyproject.domain.Role;
import com.zyproject.domain.User;
import com.zyproject.jdbc.JdbcEmailVerificationRepository;
import com.zyproject.jdbc.JdbcUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The times of a link against MySQL, which keeps whole seconds. The clock of a site runs past the second, so a
 * link has to live a day from the whole second of its letter and keep the moment of its confirmation as that
 * second, which is what reads back.
 */
@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class EmailVerificationClockIT {
    private static final Instant SENT = Instant.parse("2026-12-07T08:00:00.678Z");
    private static final Instant DAY_OVER = Instant.parse("2026-12-08T08:00:00Z");

    @Test
    void aLinkLivesADayFromTheWholeSecondOfItsLetterAndKeepsTheMomentItConfirmed() {
        DataSource dataSource = TestDatabase.dataSource();
        JdbcUserRepository users = new JdbcUserRepository(dataSource);
        AtomicReference<Instant> now = new AtomicReference<>(SENT);
        EmailVerification links = new EmailVerification(new JdbcEmailVerificationRepository(dataSource), users,
                now::get);
        String name = "clock-" + System.nanoTime();
        User reader = users.create(name, "a-hash-of-nothing", Role.READER, name + "@example.org");

        String token = links.issueFor(reader);

        now.set(DAY_OVER.minusSeconds(1).plusMillis(678));
        assertTrue(links.peek(token).isPresent(), "a second before its day is over, the link still works");
        // Still short of a whole day since the letter, and the day is over: it began at the whole second.
        now.set(SENT.plus(Duration.ofDays(1)).minusMillis(1));
        assertTrue(links.peek(token).isEmpty(), "the day of the link was over");

        now.set(SENT.plusSeconds(600));
        User confirmed = links.confirm(token).orElseThrow();

        assertEquals(Instant.parse("2026-12-07T08:10:00Z"), confirmed.emailVerifiedAt());
        assertEquals(confirmed.emailVerifiedAt(), users.findById(reader.id()).orElseThrow().emailVerifiedAt());
    }
}
