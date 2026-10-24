package org.example.be.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/** Unit tests of the in-memory sliding-window limiter (no Spring context needed). */
class SlidingWindowLimiterTest {

    private static final Duration WINDOW = Duration.ofMinutes(15);

    /** Releasing one reserved slot gives it back: two acquired then one released leaves one counted event. */
    @Test
    void releaseGivesBackOneSlot() {
        SlidingWindowLimiter limiter = new SlidingWindowLimiter();
        limiter.tryAcquire("k", 10, WINDOW);
        limiter.tryAcquire("k", 10, WINDOW);

        limiter.release("k");

        assertThat(limiter.count("k", WINDOW)).isEqualTo(1);
    }

    /** Releasing a key that was never used is a no-op: no exception and nothing gets counted. */
    @Test
    void releaseOnUnknownKeyIsNoOp() {
        SlidingWindowLimiter limiter = new SlidingWindowLimiter();

        assertThatCode(() -> limiter.release("chua-co")).doesNotThrowAnyException();
        assertThat(limiter.count("chua-co", WINDOW)).isZero();
    }
}
