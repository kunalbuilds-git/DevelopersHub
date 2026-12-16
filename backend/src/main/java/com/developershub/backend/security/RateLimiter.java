package com.developershub.backend.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory sliding-window rate limiter for the authentication endpoints.
 *
 * <p>All access to a client's window happens under a lock on that window, so a
 * client can never be given more than its budget, however many threads call in
 * at once.
 *
 * <p>Memory is bounded. At most {@link #MAX_TRACKED_CLIENTS} client windows are
 * kept, and stale windows are removed automatically as the limiter runs, so a
 * client that visits once and never returns does not keep an entry alive
 * forever. The full-map sweep is rate limited to at most one pass per window,
 * so it never runs on every request.
 *
 * <p>When the map is full the limiter does not grow, and it does not throw away
 * the budgets of clients that are still active. Instead, a request for a client
 * that has no window yet is counted against a shared overflow window, which
 * enforces the same budget. The request is therefore still rate limited, but
 * the windows of existing clients are left alone.
 */
@Component
public class RateLimiter {

    /** The most client windows that are kept at once. */
    private static final int MAX_TRACKED_CLIENTS = 50_000;

    /** The most overflow windows that are kept at once. */
    private static final int MAX_OVERFLOW_WINDOWS = 32;

    /** The shortest interval between two full-map sweeps. */
    private static final long MIN_SWEEP_INTERVAL_MILLIS = 1_000L;

    private final Clock clock;
    private final int maxTrackedClients;

    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    /** Windows shared by clients that arrive while the map is full. */
    private final Map<String, Window> overflowWindows = new ConcurrentHashMap<>();

    /** The fallback overflow window, used when the overflow map is full too. */
    private final Window sharedOverflowWindow = new Window();

    /** When the last full-map sweep ran, so sweeps stay rare. */
    private final AtomicLong lastSweepEpochMillis = new AtomicLong(Long.MIN_VALUE);

    /**
     * Held while a new window is created, so the bound on the number of
     * windows is exact even when many threads arrive at once.
     */
    private final Object creationLock = new Object();

    public RateLimiter() {
        this(Clock.systemUTC(), MAX_TRACKED_CLIENTS);
    }

    /** Visible for testing, so a test can use a small capacity and a controllable clock. */
    RateLimiter(Clock clock, int maxTrackedClients) {
        this.clock = clock;
        this.maxTrackedClients = maxTrackedClients;
    }

    /**
     * Records an attempt for the given key.
     *
     * @return true when the attempt is within the budget, false when it is not
     */
    public boolean tryAcquire(String key, int maxRequests, Duration window) {
        Instant now = clock.instant();
        sweepIfDue(now, window);

        Window bucket = windowFor(key, now, window);
        synchronized (bucket) {
            Instant cutoff = now.minus(window);
            while (!bucket.hits.isEmpty() && bucket.hits.peekFirst().isBefore(cutoff)) {
                bucket.hits.pollFirst();
            }
            if (bucket.hits.size() >= maxRequests) {
                return false;
            }
            bucket.hits.addLast(now);
            bucket.lastHitEpochMillis = now.toEpochMilli();
            return true;
        }
    }

    /**
     * Drops the windows that have not been used inside the given window.
     *
     * <p>This is called automatically by {@link #tryAcquire(String, int, Duration)};
     * it is public so that an operator or a test can also trigger it directly.
     */
    public void evictStale(Duration window) {
        removeStaleEntries(clock.instant().minus(window));
    }

    /** Used by tests to start every test from a clean slate. */
    public void reset() {
        windows.clear();
        overflowWindows.clear();
        synchronized (sharedOverflowWindow) {
            sharedOverflowWindow.hits.clear();
        }
        lastSweepEpochMillis.set(Long.MIN_VALUE);
    }

    /**
     * The window that tracks the given key, creating it when there is room.
     *
     * <p>When the map is full the key is tracked by a shared overflow window
     * instead, so the map never grows past its bound and the budgets of the
     * clients already being tracked are not reset.
     */
    private Window windowFor(String key, Instant now, Duration window) {
        Window existing = windows.get(key);
        if (existing != null) {
            return existing;
        }

        if (windows.size() >= maxTrackedClients) {
            // The map is full. Try to make room by dropping windows that have
            // fallen out of the window anyway; those clients have no budget
            // left to protect.
            sweepIfDue(now, window);
            if (windows.size() >= maxTrackedClients) {
                return overflowWindowFor(key);
            }
        }

        // The last check and the insert have to happen together, otherwise
        // several threads could each see a free slot and the map would end up
        // holding more windows than the limit allows.
        synchronized (creationLock) {
            existing = windows.get(key);
            if (existing != null) {
                return existing;
            }
            if (windows.size() >= maxTrackedClients) {
                // Another thread took the last slot while this one waited.
                return overflowWindowFor(key);
            }
            Window created = new Window();
            created.lastHitEpochMillis = now.toEpochMilli();
            windows.put(key, created);
            return created;
        }
    }

    /**
     * The shared window used when the map is full.
     *
     * <p>Windows are kept per action, so a flood of login attempts does not
     * consume the registration budget. The number of overflow windows is
     * bounded, and past that bound every action shares one window.
     */
    private Window overflowWindowFor(String key) {
        String overflowKey = overflowKeyFor(key);
        Window existing = overflowWindows.get(overflowKey);
        if (existing != null) {
            return existing;
        }
        synchronized (overflowWindows) {
            existing = overflowWindows.get(overflowKey);
            if (existing != null) {
                return existing;
            }
            if (overflowWindows.size() >= MAX_OVERFLOW_WINDOWS) {
                return sharedOverflowWindow;
            }
            Window created = new Window();
            created.lastHitEpochMillis = clock.instant().toEpochMilli();
            overflowWindows.put(overflowKey, created);
            return created;
        }
    }

    /** "login:203.0.113.5" becomes "overflow:login", so each action has its own overflow window. */
    private static String overflowKeyFor(String key) {
        int colon = key.indexOf(':');
        return colon < 0 ? "overflow:any" : "overflow:" + key.substring(0, colon);
    }

    /**
     * Runs the full-map sweep at most once per window, so the cost is spread
     * out instead of being paid on every request.
     */
    private void sweepIfDue(Instant now, Duration window) {
        long nowMillis = now.toEpochMilli();
        long last = lastSweepEpochMillis.get();
        boolean due = last == Long.MIN_VALUE
                || nowMillis - last >= Math.max(window.toMillis(), MIN_SWEEP_INTERVAL_MILLIS);
        if (!due) {
            return;
        }
        if (!lastSweepEpochMillis.compareAndSet(last, nowMillis)) {
            // Another thread is sweeping right now.
            return;
        }
        removeStaleEntries(now.minus(window));
    }

    /**
     * Removes the windows that have not been used since the cutoff.
     *
     * <p>Only windows with no activity inside the window are removed, so a
     * client that is still using its budget keeps it. The map is a
     * {@link ConcurrentHashMap}, whose iteration order says nothing about the
     * order entries were added, so nothing here depends on that order.
     */
    private void removeStaleEntries(Instant cutoff) {
        long cutoffMillis = cutoff.toEpochMilli();
        windows.entrySet().removeIf(entry -> {
            Window bucket = entry.getValue();
            if (bucket.lastHitEpochMillis > cutoffMillis) {
                return false;
            }
            synchronized (bucket) {
                // The bucket may have been used while the sweep was walking the map.
                if (bucket.lastHitEpochMillis > cutoffMillis) {
                    return false;
                }
                bucket.hits.clear();
                return true;
            }
        });
    }

    /** One client's sliding window of attempts. */
    private static final class Window {

        private final Deque<Instant> hits = new ArrayDeque<>();

        /** When the window last recorded an attempt, read without taking the lock. */
        private volatile long lastHitEpochMillis;
    }
}
