// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/** Token bucket per source server with a bounded number of tracked sources. */
final class SourceRateLimiter {
    static final int RATE_PER_SECOND = 200;
    static final int BURST = 400;
    static final int MAX_SOURCES = 4096;

    private final double ratePerMilli;
    private final double burst;
    private final int maxSources;
    private final LongSupplier clock;
    private final Map<String, double[]> buckets = new HashMap<String, double[]>();

    SourceRateLimiter(int ratePerSecond, int burst, int maxSources, LongSupplier clock) {
        this.ratePerMilli = ratePerSecond / 1000.0;
        this.burst = burst;
        this.maxSources = maxSources;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    static SourceRateLimiter standard(LongSupplier clock) {
        return new SourceRateLimiter(RATE_PER_SECOND, BURST, MAX_SOURCES, clock);
    }

    /**
     * Takes one token of the source.
     *
     * @param source verified source server id
     * @return {@code false} when the source exceeded its rate or too many sources are tracked
     */
    synchronized boolean tryAcquire(String source) {
        long now = clock.getAsLong();
        double[] bucket = buckets.get(source);
        if (bucket == null) {
            if (buckets.size() >= maxSources) {
                return false;
            }
            bucket = new double[] {burst, now};
            buckets.put(source, bucket);
        }
        double elapsed = Math.max(0, now - bucket[1]);
        bucket[0] = Math.min(burst, bucket[0] + elapsed * ratePerMilli);
        bucket[1] = now;
        if (bucket[0] < 1) {
            return false;
        }
        bucket[0] -= 1;
        return true;
    }
}
