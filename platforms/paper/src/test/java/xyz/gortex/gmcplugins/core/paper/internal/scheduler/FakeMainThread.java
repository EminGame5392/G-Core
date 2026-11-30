// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

/** Deterministic server thread: tasks run only when the test advances ticks. */
public final class FakeMainThread implements MainThread {
    public boolean primary = true;
    public boolean rejecting;
    private long now;
    private final List<Entry> entries = new ArrayList<Entry>();

    @Override public boolean isPrimaryThread() { return primary; }

    @Override
    public Cancellation runLater(Runnable task, long delayTicks) {
        return add(task, delayTicks, 0L);
    }

    @Override
    public Cancellation runRepeating(Runnable task, long delayTicks, long periodTicks) {
        return add(task, delayTicks, periodTicks);
    }

    public void tick(long ticks) {
        for (long index = 0; index < ticks; index++) {
            now++;
            for (Entry entry : new ArrayList<Entry>(entries)) {
                if (entry.cancelled || entry.due > now) continue;
                entry.task.run();
                if (entry.period > 0L) {
                    entry.due = now + entry.period;
                } else {
                    entries.remove(entry);
                }
            }
            entries.removeIf(entry -> entry.cancelled);
        }
    }

    public int pending() {
        int count = 0;
        for (Entry entry : entries) if (!entry.cancelled) count++;
        return count;
    }

    public Entry last() { return entries.get(entries.size() - 1); }

    private Cancellation add(Runnable task, long delay, long period) {
        if (rejecting) throw new RejectedExecutionException("disabled");
        Entry entry = new Entry(task, now + Math.max(1L, delay), period, delay);
        entries.add(entry);
        return () -> entry.cancelled = true;
    }

    /** Registered main-thread task. */
    public static final class Entry {
        final Runnable task;
        long due;
        public final long period;
        public final long delay;
        boolean cancelled;

        Entry(Runnable task, long due, long period, long delay) {
            this.task = task;
            this.due = due;
            this.period = period;
            this.delay = delay;
        }
    }
}
