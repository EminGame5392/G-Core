// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/**
 * G-Core owned asynchronous execution with fixed workers, a bounded queue and a bounded
 * number of delayed or repeating registrations. Bukkit's async pool is unbounded and is
 * deliberately not used.
 */
public final class BoundedAsyncExecutor implements Executor {
    private static final long ONCE_RETRY_MILLIS = 50;
    private final ThreadPoolExecutor workers;
    private final ScheduledThreadPoolExecutor timer;
    private final AtomicInteger registrations = new AtomicInteger();
    private final Set<Registration> active = ConcurrentHashMap.newKeySet();
    private final int maxRegistrations;
    private final BiConsumer<String, Throwable> failures;

    public BoundedAsyncExecutor(int threads, int queueCapacity, int maxRegistrations,
            BiConsumer<String, Throwable> failures) {
        if (threads < 1 || queueCapacity < 1 || maxRegistrations < 1) {
            throw new IllegalArgumentException("limits must be positive");
        }
        this.failures = Objects.requireNonNull(failures, "failures");
        this.maxRegistrations = maxRegistrations;
        workers = new ThreadPoolExecutor(threads, threads, 30L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(queueCapacity), daemon("G-Core Async #"),
                new ThreadPoolExecutor.AbortPolicy());
        workers.allowCoreThreadTimeOut(true);
        timer = new ScheduledThreadPoolExecutor(1, daemon("G-Core Timer #"));
        timer.setRemoveOnCancelPolicy(true);
        timer.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        timer.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
    }

    /**
     * Queues the task for a worker.
     *
     * @throws RejectedExecutionException when the queue is full or the executor is closed
     */
    @Override
    public void execute(Runnable task) {
        Objects.requireNonNull(task, "task");
        workers.execute(() -> runGuarded(task));
    }

    /**
     * Schedules a delayed or repeating task. A repeating run is skipped while the previous
     * run of the same registration is still queued or running.
     *
     * @param interval period, or {@code null} for a single run
     * @return cancellation; {@code true} only for the first effective cancel
     * @throws RejectedExecutionException when limits are exhausted or the executor is closed
     */
    public Registration schedule(Runnable task, Duration delay, Duration interval) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(delay, "delay");
        if (registrations.incrementAndGet() > maxRegistrations) {
            registrations.decrementAndGet();
            throw new RejectedExecutionException("async registration limit reached");
        }
        Registration registration = new Registration(task, interval != null);
        active.add(registration);
        try {
            registration.start(delay, interval);
        } catch (RejectedExecutionException error) {
            registration.release();
            throw error;
        }
        return registration;
    }

    /** Timer adapter for command suggestion deadlines. */
    public AutoCloseable timeout(Runnable action, long delayMillis) {
        ScheduledFuture<?> future = timer.schedule(
                () -> runGuarded(action), Math.max(0L, delayMillis), TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    public int activeRegistrations() {
        return registrations.get();
    }

    /**
     * Stops accepting work, cancels timers and waits for running tasks.
     *
     * @return {@code true} if all workers finished within the timeout
     */
    public boolean close(Duration timeout) {
        timer.shutdownNow();
        active.forEach(Registration::cancel);
        workers.shutdown();
        try {
            if (workers.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        workers.shutdownNow();
        return false;
    }

    private void runGuarded(Runnable task) {
        try {
            task.run();
        } catch (Throwable failure) {
            failures.accept("G-Core async task failed", failure);
        }
    }

    private static long saturatedNanos(Duration value) {
        if (value.getSeconds() > TimeUnit.NANOSECONDS.toSeconds(Long.MAX_VALUE / 4L)) {
            return Long.MAX_VALUE / 4L;
        }
        return value.toNanos();
    }

    private static ThreadFactory daemon(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    /** One delayed or repeating async registration. */
    public final class Registration {
        private final Runnable task;
        private final boolean repeating;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final AtomicBoolean inFlight = new AtomicBoolean();
        private final AtomicBoolean released = new AtomicBoolean();
        private volatile ScheduledFuture<?> future;

        private Registration(Runnable task, boolean repeating) {
            this.task = task;
            this.repeating = repeating;
        }

        public boolean cancel() {
            if (!cancelled.compareAndSet(false, true)) return false;
            ScheduledFuture<?> current = future;
            if (current != null) current.cancel(false);
            release();
            return true;
        }

        private synchronized void start(Duration delay, Duration interval) {
            long nanos = saturatedNanos(delay);
            bind(interval == null ? timer.schedule(this::fire, nanos, TimeUnit.NANOSECONDS)
                    : timer.scheduleWithFixedDelay(this::fire, nanos,
                            Math.max(1L, saturatedNanos(interval)), TimeUnit.NANOSECONDS));
        }

        private void bind(ScheduledFuture<?> scheduled) {
            future = scheduled;
            if (cancelled.get()) {
                scheduled.cancel(false);
            }
        }

        private void fire() {
            if (cancelled.get() || !inFlight.compareAndSet(false, true)) return;
            try {
                workers.execute(() -> {
                    try {
                        if (!cancelled.get()) runGuarded(task);
                    } finally {
                        inFlight.set(false);
                        if (!repeating) release();
                    }
                });
            } catch (RejectedExecutionException overloaded) {
                inFlight.set(false);
                if (repeating) {
                    failures.accept("G-Core async queue is full; run skipped", overloaded);
                } else {
                    retryOnce();
                }
            }
        }

        private synchronized void retryOnce() {
            if (cancelled.get()) {
                return;
            }
            try {
                bind(timer.schedule(this::fire, ONCE_RETRY_MILLIS, TimeUnit.MILLISECONDS));
            } catch (RejectedExecutionException closed) {
                release();
            }
        }

        private void release() {
            if (released.compareAndSet(false, true)) {
                active.remove(this);
                registrations.decrementAndGet();
            }
        }
    }
}
