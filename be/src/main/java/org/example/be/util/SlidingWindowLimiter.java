package org.example.be.util;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory sliding-window event counter shared by the features that throttle by key (wrong passcodes, public form
 * spam…). State is per application instance and lost on restart, which is acceptable for a single-instance deploy.
 * Memory is bounded: each key keeps at most {@link #MAX_EVENTS_PER_KEY} timestamps and a periodic job drops idle keys.
 */
@Component
public class SlidingWindowLimiter {

    /** Upper bound of remembered events per key (older ones are dropped first). */
    private static final int MAX_EVENTS_PER_KEY = 2_000;
    /** Above this many keys, a record call triggers an immediate cleanup. */
    private static final int CLEANUP_KEY_THRESHOLD = 50_000;

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    /** Events of one key plus the longest window ever used for it (so cleanup knows when it is idle). */
    private static final class Window {
        private final Deque<Long> events = new ArrayDeque<>();
        private long windowMillis;
    }

    /**
     * Counts the event and returns true while the number of events within the window stays at or below {@code max};
     * returns false (and does not count) when the limit is already reached.
     */
    public boolean tryAcquire(String key, int max, Duration window) {
        if (windows.size() > CLEANUP_KEY_THRESHOLD) {
            cleanup();
        }
        long now = System.currentTimeMillis();
        Window w = windows.computeIfAbsent(key, k -> new Window());
        synchronized (w) {
            prune(w, now, window);
            if (w.events.size() >= max) {
                return false;
            }
            add(w, now);
            return true;
        }
    }

    /** Whether the key already has at least {@code max} events inside the window (does not count anything). */
    public boolean isLimited(String key, int max, Duration window) {
        return count(key, window) >= max;
    }

    /** Number of events of the key inside the window. */
    public int count(String key, Duration window) {
        Window w = windows.get(key);
        if (w == null) {
            return 0;
        }
        synchronized (w) {
            prune(w, System.currentTimeMillis(), window);
            return w.events.size();
        }
    }

    /** Records one event for the key unconditionally (for example a failed attempt). */
    public void record(String key, Duration window) {
        if (windows.size() > CLEANUP_KEY_THRESHOLD) {
            cleanup();
        }
        long now = System.currentTimeMillis();
        Window w = windows.computeIfAbsent(key, k -> new Window());
        synchronized (w) {
            prune(w, now, window);
            add(w, now);
        }
    }

    /** Gives back one reservation of the key by removing its most recent event (no-op when the key has none). */
    public void release(String key) {
        Window w = windows.get(key);
        if (w == null) {
            return;
        }
        synchronized (w) {
            w.events.pollLast();
        }
    }

    /** Forgets every counter (used by tests to isolate cases). */
    public void clear() {
        windows.clear();
    }

    /** Every 5 minutes: drops keys whose newest event is older than the window they were used with. */
    @Scheduled(fixedDelay = 300_000, initialDelay = 300_000)
    public void cleanup() {
        long now = System.currentTimeMillis();
        windows.forEach((key, w) -> {
            synchronized (w) {
                if (w.events.isEmpty() || now - w.events.peekLast() >= w.windowMillis) {
                    windows.remove(key, w);
                }
            }
        });
    }

    /** Appends an event, dropping the oldest when the per-key cap is reached. */
    private static void add(Window w, long now) {
        if (w.events.size() >= MAX_EVENTS_PER_KEY) {
            w.events.pollFirst();
        }
        w.events.addLast(now);
    }

    /** Removes events older than the window and remembers the longest window used. */
    private static void prune(Window w, long now, Duration window) {
        long millis = window.toMillis();
        w.windowMillis = Math.max(w.windowMillis, millis);
        while (!w.events.isEmpty() && now - w.events.peekFirst() >= millis) {
            w.events.pollFirst();
        }
    }
}
