// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.data.DatabaseStatus;

class CircuitBreakerTest {
    private final AtomicLong now = new AtomicLong(1_000L);
    private final CircuitBreaker breaker = new CircuitBreaker(now::get);

    @Test
    void opensAfterFiveConnectionFailuresAndBacksOffExponentially() {
        assertEquals(DatabaseStatus.UP, breaker.status());
        for (int index = 1; index < CircuitBreaker.THRESHOLD; index++) {
            breaker.onConnectionFailure();
            assertTrue(breaker.tryAcquire());
        }
        assertEquals(DatabaseStatus.DEGRADED, breaker.status());
        breaker.onConnectionFailure();
        assertEquals(DatabaseStatus.DOWN, breaker.status());
        assertFalse(breaker.tryAcquire());

        advanceSeconds(1);
        assertTrue(breaker.tryAcquire(), "one probe after 1 s");
        assertFalse(breaker.tryAcquire(), "only one probe at a time");
        breaker.onConnectionFailure();
        advanceSeconds(1);
        assertFalse(breaker.tryAcquire(), "backoff doubled to 2 s");
        advanceSeconds(1);
        assertTrue(breaker.tryAcquire());

        for (int index = 0; index < 10; index++) {
            breaker.onConnectionFailure();
        }
        advanceSeconds(59);
        assertFalse(breaker.tryAcquire());
        advanceSeconds(1);
        assertTrue(breaker.tryAcquire(), "backoff is capped at 60 s");

        breaker.onSuccess();
        assertEquals(DatabaseStatus.UP, breaker.status());
        assertTrue(breaker.tryAcquire());
    }

    private void advanceSeconds(long seconds) {
        now.addAndGet(TimeUnit.SECONDS.toNanos(seconds));
    }
}
