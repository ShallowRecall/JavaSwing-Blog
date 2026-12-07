package com.zyproject.site;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThrottleTest {
    private static final Instant MONDAY = Instant.parse("2021-01-04T00:00:00Z");
    private static final Duration MINUTE = Duration.ofMinutes(1);

    private final SiteFakes.Limits rows = new SiteFakes.Limits();
    private final AtomicReference<Instant> now = new AtomicReference<>(MONDAY);
    private final Throttle throttle = new Throttle(rows, now::get);

    @Test
    void theUsesOfAWindowAreCountedTogether() {
        for (int i = 0; i < 5; i++) {
            assertTrue(throttle.allow("key", 5, MINUTE));
        }
        now.set(MONDAY.plusSeconds(59));

        assertFalse(throttle.allow("key", 5, MINUTE));
    }

    @Test
    void theWindowBeginsAtTheFirstUseAndTheCountStartsAgainWhenItEnds() {
        assertTrue(throttle.allow("key", 1, MINUTE));
        now.set(MONDAY.plusSeconds(30));
        assertFalse(throttle.allow("key", 1, MINUTE));
        now.set(MONDAY.plusSeconds(59));
        assertFalse(throttle.allow("key", 1, MINUTE), "a use does not move the end of the window");
        now.set(MONDAY.plusSeconds(60));

        assertTrue(throttle.allow("key", 1, MINUTE));
        assertFalse(throttle.allow("key", 1, MINUTE));
    }

    @Test
    void aLimitIsKnownToWhoeverReadsTheSameStore() {
        assertTrue(new Throttle(rows, now::get).allow("key", 2, MINUTE));
        assertTrue(new Throttle(rows, now::get).allow("key", 2, MINUTE));

        assertFalse(new Throttle(rows, now::get).allow("key", 2, MINUTE));
    }

    @Test
    void keysAreCountedApart() {
        assertTrue(throttle.allow("sign up by address 1", 1, MINUTE));

        assertFalse(throttle.allow("sign up by address 1", 1, MINUTE));
        assertTrue(throttle.allow("sign up by address 2", 1, MINUTE));
    }

    @Test
    void countsThatHaveRunOutAreSweptAboutOnceAMinute() {
        rows.countUse("stale", MONDAY.minusSeconds(120), MONDAY.minusSeconds(60));
        assertTrue(throttle.allow("key", 5, MINUTE));
        assertFalse(rows.rows.containsKey("stale"));

        rows.countUse("stale again", MONDAY.minusSeconds(120), MONDAY.minusSeconds(60));
        now.set(MONDAY.plusSeconds(30));
        assertTrue(throttle.allow("key", 5, MINUTE));
        assertTrue(rows.rows.containsKey("stale again"), "a sweep comes at most once a minute");

        now.set(MONDAY.plusSeconds(60));
        assertTrue(throttle.allow("key", 5, MINUTE));
        assertFalse(rows.rows.containsKey("stale again"));
    }
}
