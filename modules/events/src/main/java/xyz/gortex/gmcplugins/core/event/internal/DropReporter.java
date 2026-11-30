// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;

/**
 * Reports a repeating problem at most once per interval with the number of occurrences, so a
 * flood of drops cannot flood the server log.
 */
public final class DropReporter {
    /** Default interval between reports. */
    public static final long INTERVAL_MILLIS = 60_000L;

    private final GCoreProblem problem;
    private final Consumer<GCoreProblem> diagnostics;
    private final LongSupplier clock;
    private final long intervalMillis;
    private final AtomicLong pending = new AtomicLong();
    private final AtomicLong nextReport;

    public DropReporter(GCoreProblem problem, Consumer<GCoreProblem> diagnostics,
            LongSupplier clock, long intervalMillis) {
        this.problem = Objects.requireNonNull(problem, "problem");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.intervalMillis = intervalMillis;
        this.nextReport = new AtomicLong(Long.MIN_VALUE);
    }

    /** Counts one occurrence and reports when the interval has passed. */
    public void record() {
        pending.incrementAndGet();
        long now = clock.getAsLong();
        long next = nextReport.get();
        if (now >= next && nextReport.compareAndSet(next, now + intervalMillis)) {
            long count = pending.getAndSet(0);
            Map<String, String> context = new java.util.LinkedHashMap<String, String>(problem.context());
            context.put("count", Long.toString(count));
            diagnostics.accept(problem.withContext(context));
        }
    }
}
