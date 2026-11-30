// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.data.DatabaseStatus;

/**
 * Connection-failure breaker of one profile. After {@value #THRESHOLD} consecutive connection
 * failures it opens; after a backoff of 1 s doubling up to 60 s it lets one probe through.
 * SQL errors on a working connection do not count.
 */
final class CircuitBreaker {
    static final int THRESHOLD = 5;
    static final long FIRST_BACKOFF_NANOS = TimeUnit.SECONDS.toNanos(1);
    static final long MAX_BACKOFF_NANOS = TimeUnit.SECONDS.toNanos(60);

    private final LongSupplier clock;
    private int consecutiveFailures;
    private boolean open;
    private boolean probing;
    private long backoffNanos = FIRST_BACKOFF_NANOS;
    private long retryAt;

    CircuitBreaker(LongSupplier clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Asks permission to use a connection.
     *
     * @return {@code true} when the operation may proceed
     */
    synchronized boolean tryAcquire() {
        if (!open) {
            return true;
        }
        if (probing || clock.getAsLong() - retryAt < 0) {
            return false;
        }
        probing = true;
        return true;
    }

    synchronized void onSuccess() {
        consecutiveFailures = 0;
        open = false;
        probing = false;
        backoffNanos = FIRST_BACKOFF_NANOS;
    }

    synchronized void onConnectionFailure() {
        consecutiveFailures++;
        if (open) {
            probing = false;
            backoffNanos = Math.min(MAX_BACKOFF_NANOS, backoffNanos * 2);
            retryAt = clock.getAsLong() + backoffNanos;
        } else if (consecutiveFailures >= THRESHOLD) {
            open = true;
            retryAt = clock.getAsLong() + backoffNanos;
        }
    }

    synchronized DatabaseStatus status() {
        if (open) {
            return DatabaseStatus.DOWN;
        }
        return consecutiveFailures > 0 ? DatabaseStatus.DEGRADED : DatabaseStatus.UP;
    }
}
