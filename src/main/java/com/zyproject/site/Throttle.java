package com.zyproject.site;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Counts what each key did in the window just passed, and says whether one more would stay within a limit.
 * A use is counted when asked about, so that requests arriving together are counted together.
 */
public final class Throttle {
    private static final int MANY_KEYS = 5_000;
    private static final Duration KEPT = Duration.ofHours(1);
    private static final Duration SWEEP_EVERY = Duration.ofMinutes(1);

    private final Supplier<Instant> clock;
    private final Map<String, ArrayDeque<Instant>> uses = new HashMap<>();
    private Instant sweptAt = Instant.EPOCH;

    public Throttle() {
        this(Instant::now);
    }

    Throttle(Supplier<Instant> clock) {
        this.clock = clock;
    }

    /** Counts one use of the key now, and tells whether the uses of the window are still within the limit. */
    synchronized boolean allow(String key, int limit, Duration window) {
        Instant now = clock.get();
        ArrayDeque<Instant> recent = uses.computeIfAbsent(key, any -> new ArrayDeque<>());
        Instant beforeTheWindow = now.minus(window);
        while (!recent.isEmpty() && !recent.getFirst().isAfter(beforeTheWindow)) {
            recent.removeFirst();
        }
        recent.addLast(now);
        forgetUnused(now);
        return recent.size() <= limit;
    }

    /** When strangers have filled the map with keys they used once, drops every key unused for an hour. */
    private void forgetUnused(Instant now) {
        if (uses.size() <= MANY_KEYS || sweptAt.plus(SWEEP_EVERY).isAfter(now)) {
            return;
        }
        sweptAt = now;
        Instant stale = now.minus(KEPT);
        uses.entrySet().removeIf(entry -> entry.getValue().getLast().isBefore(stale));
    }
}
