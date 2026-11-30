// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.time.Duration;
import java.util.Objects;

/** Converts G-Core durations to server ticks (50 ms), rounding up. */
public final class Ticks {
    /** Upper bound that keeps Bukkit tick arithmetic far from overflow. */
    public static final long MAX_TICKS = Long.MAX_VALUE / 4L;
    private static final long NANOS_PER_TICK = 50_000_000L;

    private Ticks() {
        throw new AssertionError("No instances");
    }

    /**
     * Returns the delay in ticks; zero stays zero.
     *
     * @param delay non-negative delay
     * @return ticks rounded up
     */
    public static long delay(Duration delay) {
        Duration checked = Objects.requireNonNull(delay, "delay");
        if (checked.isNegative()) throw new IllegalArgumentException("delay must not be negative");
        if (checked.getSeconds() >= MAX_TICKS / 20L) return MAX_TICKS;
        long nanos = checked.toNanos();
        return Math.min(MAX_TICKS, (nanos + NANOS_PER_TICK - 1L) / NANOS_PER_TICK);
    }

    /**
     * Returns a repeating period in ticks, at least one tick.
     *
     * @param period positive period
     * @return ticks rounded up, never zero
     */
    public static long period(Duration period) {
        Duration checked = Objects.requireNonNull(period, "period");
        if (checked.isZero() || checked.isNegative()) {
            throw new IllegalArgumentException("period must be positive");
        }
        return Math.max(1L, delay(checked));
    }
}
