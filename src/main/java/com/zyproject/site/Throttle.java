package com.zyproject.site;

import com.zyproject.repository.LimitRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;

/**
 * Counts what each key did in the window just passed, and says whether one more would stay within a limit.
 * The counts are kept in the database, so they outlive a restart. A key's window is fixed: it begins at the
 * key's first use and ends one window later, when the count starts again. A use is counted when asked about,
 * so that requests arriving together are counted together.
 */
public final class Throttle {
    private static final Duration SWEEP_EVERY = Duration.ofMinutes(1);

    private final LimitRepository limits;
    private final Supplier<Instant> clock;
    private volatile Instant sweptAt = Instant.EPOCH;

    public Throttle(LimitRepository limits) {
        this(limits, Instant::now);
    }

    Throttle(LimitRepository limits, Supplier<Instant> clock) {
        this.limits = limits;
        this.clock = clock;
    }

    /** Counts one use of the key now, and tells whether the uses of the window are still within the limit. */
    boolean allow(String key, int limit, Duration window) {
        Instant now = clock.get();
        forgetExpired(now);
        return limits.countUse(key, now, now.plus(window)) <= limit;
    }

    /** Strangers bring new keys all the time, so the rows that have run out are swept about once a minute. */
    private void forgetExpired(Instant now) {
        if (sweptAt.plus(SWEEP_EVERY).isAfter(now)) {
            return;
        }
        sweptAt = now;
        limits.forgetExpired(now);
    }
}
