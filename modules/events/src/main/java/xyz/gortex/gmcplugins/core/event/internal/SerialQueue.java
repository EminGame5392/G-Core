// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded queue of one subscription. Tasks run one at a time and in offer order on the
 * executor; at most one drain task of the queue is pending on the executor at any time.
 */
public final class SerialQueue {
    /** Tasks run by one drain before yielding the executor thread. */
    static final int BATCH = 64;

    private final ArrayBlockingQueue<Runnable> tasks;
    private final Executor executor;
    private final AtomicBoolean scheduled = new AtomicBoolean();
    private volatile boolean closed;

    public SerialQueue(int capacity, Executor executor) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.tasks = new ArrayBlockingQueue<Runnable>(capacity);
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    /**
     * Queues a task. Tasks must not throw; a throwing task is skipped.
     *
     * @param task task
     * @return {@code false} when the queue is full, closed or the executor rejected the drain
     */
    public boolean offer(Runnable task) {
        Objects.requireNonNull(task, "task");
        if (closed || !tasks.offer(task)) {
            return false;
        }
        return schedule();
    }

    public int size() {
        return tasks.size();
    }

    public boolean closed() {
        return closed;
    }

    /** Discards queued tasks; a task already running finishes. */
    public void close() {
        closed = true;
        tasks.clear();
    }

    private boolean schedule() {
        if (!scheduled.compareAndSet(false, true)) {
            return true;
        }
        try {
            executor.execute(this::drain);
            return true;
        } catch (RejectedExecutionException rejected) {
            tasks.clear();
            scheduled.set(false);
            return false;
        }
    }

    private void drain() {
        try {
            for (int index = 0; index < BATCH && !closed; index++) {
                Runnable task = tasks.poll();
                if (task == null) {
                    break;
                }
                try {
                    task.run();
                } catch (RuntimeException ignored) {
                    // Tasks report their own failures; the queue keeps draining.
                }
            }
        } finally {
            scheduled.set(false);
        }
        if (closed) {
            tasks.clear();
        } else if (!tasks.isEmpty()) {
            schedule();
        }
    }
}
