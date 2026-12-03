package io.github.morganbyte.zpenz.api.auth;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AttemptLimiterTest {

    private Instant now = Instant.parse("2026-12-03T12:00:00Z");

    private final Clock clock = new Clock() {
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
    };

    private final AttemptLimiter limiter = new AttemptLimiter(clock, 2, 5, 1);

    @Test
    void blocksAnEmailUntilTheWindowEnds() {
        limiter.login("ana");
        limiter.login("ana");
        assertThatThrownBy(() -> limiter.login("ana")).isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> limiter.login("luis")).doesNotThrowAnyException();

        now = now.plus(AttemptLimiter.LOGIN_WINDOW).plus(Duration.ofSeconds(1));
        assertThatCode(() -> limiter.login("ana")).doesNotThrowAnyException();
    }

    @Test
    void aSuccessClearsTheEmail() {
        limiter.login("ana");
        limiter.login("ana");
        limiter.loginSucceeded("ana");
        assertThatCode(() -> limiter.login("ana")).doesNotThrowAnyException();
    }

    @Test
    void limitsAllLoginsAndRegistrations() {
        for (int i = 0; i < 5; i++) {
            limiter.login("persona" + i);
        }
        assertThatThrownBy(() -> limiter.login("otra")).isInstanceOf(TooManyAttemptsException.class);
        limiter.register();
        assertThatThrownBy(limiter::register).isInstanceOf(TooManyAttemptsException.class);
    }
}
