package com.zyproject.repository;

import java.time.Instant;

public interface LimitRepository {
    /**
     * Counts one use of the key at the given time and tells how many uses the key has had in its window, this one
     * included. A key's window begins at its first use and ends at the time given then; a use after that begins a
     * new window. Uses asked for together are counted one after the other.
     */
    int countUse(String key, Instant now, Instant windowEnds);

    /** Forgets every count whose window has run out. */
    void forgetExpired(Instant now);
}
