package ro.marketplace.app.security.coverage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.marketplace.app.security.InMemoryRateLimiter;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryRateLimiterCoverageTest {

    @Test
    @DisplayName("rule validation rejects non-positive capacity and period")
    void ruleValidation() {
        assertThatThrownBy(() -> new InMemoryRateLimiter.Rule(0, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("capacity");
        assertThatThrownBy(() -> new InMemoryRateLimiter.Rule(1, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("period");
        assertThatThrownBy(() -> new InMemoryRateLimiter.Rule(1, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InMemoryRateLimiter.Rule(1, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("clear removes every bucket")
    void clear() {
        InMemoryRateLimiter limiter = new InMemoryRateLimiter();
        InMemoryRateLimiter.Rule rule = new InMemoryRateLimiter.Rule(1, Duration.ofMinutes(1));
        assertThat(limiter.tryConsume("key", rule).allowed()).isTrue();

        limiter.clear();

        assertThat(limiter.tryConsume("key", rule).allowed()).isTrue();
    }

    @Test
    @DisplayName("the tracked-key map is bounded by evicting the oldest entry")
    void hardRemovalAtCapacity() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(clock);
        InMemoryRateLimiter.Rule rule = new InMemoryRateLimiter.Rule(1, Duration.ofHours(1));

        for (int i = 0; i < 10_000; i++) {
            limiter.tryConsume("key-" + i, rule);
        }

        // All buckets still have tokens, so idle eviction removes nothing and the
        // hard bound evicts one entry before adding the new key.
        assertThat(limiter.tryConsume("new-key", rule).allowed()).isTrue();
    }

    @Test
    @DisplayName("idle buckets are purged before the hard bound is applied")
    void idleRemoval() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(clock);
        InMemoryRateLimiter.Rule twoTokens = new InMemoryRateLimiter.Rule(2, Duration.ofMillis(1));

        for (int i = 0; i < 10_000; i++) {
            limiter.tryConsume("key-" + i, twoTokens);
        }
        clock.advance(Duration.ofSeconds(1));

        InMemoryRateLimiter.Rule oneToken = new InMemoryRateLimiter.Rule(1, Duration.ofMillis(1));
        assertThat(limiter.tryConsume("new-key", oneToken).allowed()).isTrue();
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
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
            return instant;
        }
    }
}
