package com.developershub.backend.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    /** The most client windows the production limiter keeps at once. */
    private static final int TRACKED_CLIENT_LIMIT = 50_000;

    private RateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        rateLimiter = new RateLimiter();
    }

    @Test
    void allowsExactlyMaxRequestsWithinTheWindow() {
        Duration window = Duration.ofSeconds(30);

        for (int i = 0; i < 3; i++) {
            assertThat(rateLimiter.tryAcquire("client", 3, window)).isTrue();
        }

        assertThat(rateLimiter.tryAcquire("client", 3, window)).isFalse();
    }

    @Test
    void tracksDifferentKeysIndependently() {
        Duration window = Duration.ofSeconds(30);

        assertThat(rateLimiter.tryAcquire("client-a", 1, window)).isTrue();
        assertThat(rateLimiter.tryAcquire("client-b", 1, window)).isTrue();

        assertThat(rateLimiter.tryAcquire("client-a", 1, window)).isFalse();
        assertThat(rateLimiter.tryAcquire("client-b", 1, window)).isFalse();
    }

    @Test
    void allowsTheClientAgainAfterTheWindowElapses() throws InterruptedException {
        Duration window = Duration.ofMillis(50);

        assertThat(rateLimiter.tryAcquire("client", 1, window)).isTrue();
        assertThat(rateLimiter.tryAcquire("client", 1, window)).isFalse();

        Thread.sleep(120);

        assertThat(rateLimiter.tryAcquire("client", 1, window)).isTrue();
    }

    @Test
    void evictStaleDropsWindowsWithoutRecentHits() throws InterruptedException {
        Duration window = Duration.ofMillis(50);
        for (int i = 0; i <= TRACKED_CLIENT_LIMIT; i++) {
            rateLimiter.tryAcquire("client-" + i, 1, window);
        }

        // The map never grows past its bound, however many clients arrive.
        assertThat(trackedWindows()).hasSizeLessThanOrEqualTo(TRACKED_CLIENT_LIMIT);

        Thread.sleep(120);
        rateLimiter.evictStale(window);

        assertThat(trackedWindows()).isEmpty();
        // The limiter keeps working after the map has been pruned.
        assertThat(rateLimiter.tryAcquire("client-0", 1, window)).isTrue();
    }

    @Test
    void evictStaleKeepsWindowsThatStillHaveRecentHits() {
        Duration window = Duration.ofMinutes(5);
        for (int i = 0; i <= TRACKED_CLIENT_LIMIT; i++) {
            rateLimiter.tryAcquire("client-" + i, 1, window);
        }

        rateLimiter.evictStale(window);

        // Every window was used inside the window, so none of them was thrown
        // away, and the map is still at its bound.
        assertThat(trackedWindows()).hasSize(TRACKED_CLIENT_LIMIT);
    }

    @Test
    void evictStaleIsANoOpWhileTheClientCountIsBelowTheBound() {
        Duration window = Duration.ofMinutes(5);
        rateLimiter.tryAcquire("client-a", 1, window);
        rateLimiter.tryAcquire("client-b", 1, window);

        rateLimiter.evictStale(window);

        assertThat(trackedWindows()).hasSize(2);
    }

    @Test
    void resetClearsAllState() {
        Duration window = Duration.ofSeconds(30);
        rateLimiter.tryAcquire("client", 1, window);
        assertThat(rateLimiter.tryAcquire("client", 1, window)).isFalse();

        rateLimiter.reset();

        assertThat(trackedWindows()).isEmpty();
        assertThat(rateLimiter.tryAcquire("client", 1, window)).isTrue();
    }

    @Test
    void neverExceedsTheLimitWhenManyThreadsHitTheSameKey() throws InterruptedException {
        int limit = 50;
        int threadCount = 16;
        int attemptsPerThread = 25;
        Duration window = Duration.ofMinutes(5);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(threadCount);
        AtomicInteger allowed = new AtomicInteger();

        try {
            for (int i = 0; i < threadCount; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        for (int attempt = 0; attempt < attemptsPerThread; attempt++) {
                            if (rateLimiter.tryAcquire("hot-key", limit, window)) {
                                allowed.incrementAndGet();
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        finished.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(finished.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(allowed.get()).isEqualTo(limit);
    }

    // ------------------------------------------------- automatic eviction

    @Test
    void removesStaleWindowsWithoutBeingAskedTo() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, 100);
        Duration window = Duration.ofMinutes(5);

        limiter.tryAcquire("client-a", 1, window);
        limiter.tryAcquire("client-b", 1, window);
        assertThat(trackedWindows(limiter)).hasSize(2);

        // Move past the window and make one more call. The sweep has to happen
        // on its own, without anybody calling evictStale.
        clock.advance(Duration.ofMinutes(10));
        limiter.tryAcquire("client-c", 1, window);

        assertThat(trackedWindows(limiter)).containsOnlyKeys("client-c");
    }

    @Test
    void keepsWindowsThatWereUsedInsideTheWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, 100);
        Duration window = Duration.ofMinutes(5);

        assertThat(limiter.tryAcquire("client-a", 5, window)).isTrue();
        clock.advance(Duration.ofMinutes(1));

        limiter.evictStale(window);

        // The client was used a minute ago, so it is still inside its window
        // and keeps both its entry and its budget.
        assertThat(trackedWindows(limiter)).containsOnlyKeys("client-a");
        for (int i = 0; i < 4; i++) {
            assertThat(limiter.tryAcquire("client-a", 5, window)).isTrue();
        }
        assertThat(limiter.tryAcquire("client-a", 5, window)).isFalse();
    }

    @Test
    void stillRateLimitsAfterItHasSwept() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, 100);
        Duration window = Duration.ofMinutes(5);

        assertThat(limiter.tryAcquire("client", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("client", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("client", 2, window)).isFalse();

        clock.advance(Duration.ofMinutes(10));
        limiter.tryAcquire("other-client", 1, window);

        // The old client's window has gone, so it starts again, and the limit
        // is still being enforced.
        assertThat(limiter.tryAcquire("client", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("client", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("client", 2, window)).isFalse();
    }

    @Test
    void doesNotSweepOnEveryRequest() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, 100);
        Duration window = Duration.ofMinutes(5);

        limiter.tryAcquire("client-a", 1, window);
        // The first call triggers the initial sweep, which sets the time for
        // the next one.
        clock.advance(Duration.ofSeconds(1));
        limiter.tryAcquire("client-b", 1, window);

        // Both windows are still there because the window is five minutes long
        // and the sweep is not due again yet.
        assertThat(trackedWindows(limiter)).containsOnlyKeys("client-a", "client-b");
    }

    // ------------------------------------------------------------- capacity

    @Test
    void neverTracksMoreClientsThanTheLimit() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        int limit = 50;
        RateLimiter limiter = new RateLimiter(clock, limit);
        Duration window = Duration.ofMinutes(5);

        for (int i = 0; i < limit * 4; i++) {
            limiter.tryAcquire("client-" + i, 1, window);
        }

        assertThat(trackedWindows(limiter)).hasSizeLessThanOrEqualTo(limit);
    }

    @Test
    void keepsTheBudgetsOfActiveClientsWhenTheMapIsFull() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        int limit = 2;
        RateLimiter limiter = new RateLimiter(clock, limit);
        Duration window = Duration.ofMinutes(5);

        assertThat(limiter.tryAcquire("login:client-a", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("login:client-b", 2, window)).isTrue();

        // The map is full now, so this new client goes to the overflow window.
        assertThat(limiter.tryAcquire("login:client-c", 2, window)).isTrue();

        // The clients that were already being tracked keep their budgets.
        assertThat(limiter.tryAcquire("login:client-a", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("login:client-a", 2, window)).isFalse();
        assertThat(limiter.tryAcquire("login:client-b", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("login:client-b", 2, window)).isFalse();
    }

    @Test
    void rateLimitsNewClientsEvenWhenTheMapIsFull() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        int limit = 1;
        RateLimiter limiter = new RateLimiter(clock, limit);
        Duration window = Duration.ofMinutes(5);

        limiter.tryAcquire("login:client-a", 3, window);

        // The map is full, but a new client must still be limited rather than
        // being let through without a budget. The three attempts below share
        // one overflow window, so the fourth one is the one that is refused.
        assertThat(limiter.tryAcquire("login:client-b", 3, window)).isTrue();
        assertThat(limiter.tryAcquire("login:client-c", 3, window)).isTrue();
        assertThat(limiter.tryAcquire("login:client-d", 3, window)).isTrue();
        assertThat(limiter.tryAcquire("login:client-e", 3, window)).isFalse();
    }

    @Test
    void givesEachActionItsOwnOverflowBudget() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, 1);
        Duration window = Duration.ofMinutes(5);

        limiter.tryAcquire("login:client-a", 2, window);
        // The map is full, so this one goes to the login overflow window.
        limiter.tryAcquire("login:client-b", 2, window);

        // Registration has its own overflow window, so it is not affected by
        // the login flood.
        assertThat(limiter.tryAcquire("register:client-c", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("register:client-d", 2, window)).isTrue();
        assertThat(limiter.tryAcquire("register:client-e", 2, window)).isFalse();
    }

    @Test
    void freesSpaceAgainOnceTheMapHasBeenSwept() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, 2);
        Duration window = Duration.ofMinutes(5);

        limiter.tryAcquire("login:client-a", 1, window);
        limiter.tryAcquire("login:client-b", 1, window);
        limiter.tryAcquire("login:client-c", 1, window);
        assertThat(trackedWindows(limiter)).hasSize(2);

        clock.advance(Duration.ofMinutes(10));
        limiter.tryAcquire("login:client-d", 1, window);

        // The stale windows have gone and the new client has a window of its own.
        assertThat(trackedWindows(limiter)).containsOnlyKeys("login:client-d");
    }

    // ----------------------------------------------------------- concurrency

    @Test
    void neverExceedsTheLimitWhenManyThreadsInsertDifferentKeys() throws InterruptedException {
        int limit = 20;
        int threadCount = 16;
        int keysPerThread = 50;
        int maxTracked = 100;
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        RateLimiter limiter = new RateLimiter(clock, maxTracked);
        Duration window = Duration.ofMinutes(5);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(threadCount);

        try {
            for (int i = 0; i < threadCount; i++) {
                int thread = i;
                pool.submit(() -> {
                    try {
                        start.await();
                        for (int key = 0; key < keysPerThread; key++) {
                            limiter.tryAcquire("client-" + thread + "-" + key, limit, window);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        finished.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(finished.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        // The map stayed inside its bound even though many threads were adding
        // to it at once.
        assertThat(trackedWindows(limiter)).hasSizeLessThanOrEqualTo(maxTracked);
    }

    @SuppressWarnings("unchecked")
    private Map<String, ?> trackedWindows() {
        return (Map<String, ?>) ReflectionTestUtils.getField(rateLimiter, "windows");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> trackedWindows(RateLimiter limiter) {
        return (Map<String, ?>) ReflectionTestUtils.getField(limiter, "windows");
    }

    /** A clock the test moves by hand, so nothing has to wait for real time. */
    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration amount) {
            now = now.plus(amount);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
