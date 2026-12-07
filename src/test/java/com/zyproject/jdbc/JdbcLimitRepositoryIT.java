package com.zyproject.jdbc;

import com.zyproject.TestDatabase;
import com.zyproject.repository.LimitRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@EnabledIfSystemProperty(named = "blog.it", matches = "true", disabledReason = "Set -Dblog.it=true to run database integration tests; Docker is required")
class JdbcLimitRepositoryIT {
    private static final Instant MONDAY = Instant.parse("2021-01-04T00:00:00Z");
    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final LimitRepository limits = new JdbcLimitRepository(TestDatabase.dataSource());

    @Test
    void usesAreCountedInTheWindowThatBeganAtTheFirstOne() {
        String key = UUID.randomUUID().toString();
        Instant windowEnds = MONDAY.plus(WINDOW);

        assertEquals(1, limits.countUse(key, MONDAY, windowEnds));
        assertEquals(2, limits.countUse(key, MONDAY.plusSeconds(30), MONDAY.plusSeconds(30).plus(WINDOW)));
        assertEquals(3, limits.countUse(key, MONDAY.plus(WINDOW).minusSeconds(1), MONDAY.plus(WINDOW).minusSeconds(1).plus(WINDOW)));

        assertEquals(1, limits.countUse(key, MONDAY.plus(WINDOW), MONDAY.plus(WINDOW).plus(WINDOW)),
                "a use at the moment the window ends begins the next one");
        assertEquals(1, limits.countUse(UUID.randomUUID().toString(), MONDAY, MONDAY.plus(WINDOW)), "keys count apart");
    }

    @Test
    void usesAskedForTogetherAreCountedOneAfterTheOther() throws Exception {
        String key = UUID.randomUUID().toString();
        int callers = 40;
        ExecutorService pool = Executors.newFixedThreadPool(callers);
        CountDownLatch together = new CountDownLatch(1);
        try {
            List<Future<Integer>> asked = new ArrayList<>();
            for (int i = 0; i < callers; i++) {
                asked.add(pool.submit(() -> {
                    together.await();
                    return limits.countUse(key, MONDAY, MONDAY.plus(WINDOW));
                }));
            }
            together.countDown();
            List<Integer> counts = new ArrayList<>();
            for (Future<Integer> result : asked) {
                counts.add(result.get(30, TimeUnit.SECONDS));
            }
            counts.sort(null);
            List<Integer> expected = new ArrayList<>();
            for (int i = 1; i <= callers; i++) {
                expected.add(i);
            }
            assertEquals(expected, counts);
            assertEquals(5, counts.stream().filter(count -> count <= 5).count(), "the first five are within a limit of five");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void countsThatHaveRunOutAreForgottenAndTheOthersStay() {
        String running = UUID.randomUUID().toString();
        String runOut = UUID.randomUUID().toString();
        String justNow = UUID.randomUUID().toString();
        limits.countUse(running, MONDAY, MONDAY.plusSeconds(60));
        limits.countUse(runOut, MONDAY.minusSeconds(120), MONDAY.minusSeconds(60));
        limits.countUse(justNow, MONDAY.minusSeconds(60), MONDAY);

        limits.forgetExpired(MONDAY);

        assertEquals(2, limits.countUse(running, MONDAY, MONDAY.plusSeconds(60)));
        assertEquals(1, limits.countUse(runOut, MONDAY, MONDAY.plusSeconds(60)));
        assertEquals(1, limits.countUse(justNow, MONDAY, MONDAY.plusSeconds(60)));
    }
}
