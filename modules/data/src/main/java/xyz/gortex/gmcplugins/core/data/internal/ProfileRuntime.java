// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseHealth;

/**
 * Bounded workers, queue, timeouts and circuit breaker of one profile. A full queue fails
 * immediately; operation timeouts include queue time.
 */
final class ProfileRuntime {
    private static final int QUEUED = 0;
    private static final int RUNNING = 1;
    private static final int FINISHING = 2;
    private static final int DONE = 3;
    private static final int ABANDONED = 4;

    private final String name;
    private final ProfileSettings settings;
    private final ConnectionProvider provider;
    private final ScheduledExecutorService timer;
    private final CircuitBreaker breaker;
    private final ThreadPoolExecutor executor;
    private final Set<Operation<?>> running = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    ProfileRuntime(
            String name,
            ProfileSettings settings,
            ConnectionProvider provider,
            ScheduledExecutorService timer,
            LongSupplier clock) {
        this.name = Objects.requireNonNull(name, "name");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.provider = Objects.requireNonNull(provider, "provider");
        this.timer = Objects.requireNonNull(timer, "timer");
        this.breaker = new CircuitBreaker(clock);
        int threads = settings.workerThreads();
        this.executor = new ThreadPoolExecutor(threads, threads, 60L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(settings.queueCapacity()),
                DaemonThreads.factory("gcore-db-" + name), new ThreadPoolExecutor.AbortPolicy());
        this.executor.allowCoreThreadTimeOut(true);
    }

    String name() {
        return name;
    }

    ProfileSettings settings() {
        return settings;
    }

    ConnectionProvider provider() {
        return provider;
    }

    /**
     * Queues work that receives a raw connection. The work owns transaction control.
     *
     * @param work connection work
     * @param timeout timeout from submission, or {@code null} for none
     * @param <T> result type
     * @return cancellable future completed on a worker thread
     */
    <T> CompletableFuture<T> submit(ConnectionWork<T> work, Duration timeout) {
        Operation<T> operation = new Operation<T>(Objects.requireNonNull(work, "work"));
        if (closed) {
            operation.abandon(DatabaseErrors.of(DatabaseException.CLOSED));
            return operation;
        }
        try {
            executor.execute(operation);
        } catch (RejectedExecutionException rejected) {
            operation.abandon(DatabaseErrors.of(closed || executor.isShutdown()
                    ? DatabaseException.CLOSED : DatabaseException.QUEUE_FULL));
            return operation;
        }
        if (timeout != null) {
            try {
                operation.timeoutTask = timer.schedule(
                        () -> operation.abandon(DatabaseErrors.of(DatabaseException.TIMEOUT)),
                        timeout.toNanos(), TimeUnit.NANOSECONDS);
            } catch (RejectedExecutionException stopping) {
                // The service is stopping; close() fails or awaits this operation.
                return operation;
            }
            if (operation.isDone()) {
                operation.timeoutTask.cancel(false);
            }
        }
        return operation;
    }

    DatabaseHealth health() {
        return DatabaseHealth.of(breaker.status(), executor.getQueue().size(), provider.active());
    }

    /**
     * Rejects new work, fails queued work with {@code DB_CLOSED}, waits for running work and
     * closes the connections.
     *
     * @param grace time to wait for running work
     * @return {@code true} when running work finished in time
     */
    boolean close(Duration grace) {
        closed = true;
        List<Runnable> queued = new ArrayList<Runnable>();
        executor.getQueue().drainTo(queued);
        for (Runnable task : queued) {
            ((Operation<?>) task).abandon(DatabaseErrors.of(DatabaseException.CLOSED));
        }
        executor.shutdown();
        boolean finished;
        try {
            finished = executor.awaitTermination(grace.toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            finished = false;
        }
        if (!finished) {
            for (Operation<?> operation : running) {
                operation.abandon(DatabaseErrors.of(DatabaseException.CLOSED));
            }
            executor.shutdownNow();
        }
        provider.close();
        return finished;
    }

    /** Work that receives a raw connection and its operation control. */
    @FunctionalInterface
    interface ConnectionWork<T> {
        T execute(Connection connection, Operation<T> operation) throws SQLException;
    }

    /** One queued operation and its future. External completion is ignored. */
    final class Operation<T> extends CompletableFuture<T> implements Runnable {
        private final ConnectionWork<T> work;
        private final AtomicInteger state = new AtomicInteger(QUEUED);
        private volatile Connection connection;
        private volatile boolean aborted;
        private volatile ScheduledFuture<?> timeoutTask;

        private Operation(ConnectionWork<T> work) {
            this.work = work;
        }

        /**
         * Claims the right to commit. Fails when the operation timed out or was cancelled.
         *
         * @return {@code true} when the work may commit
         */
        boolean tryFinish() {
            return state.compareAndSet(RUNNING, FINISHING);
        }

        @Override
        public void run() {
            if (!state.compareAndSet(QUEUED, RUNNING)) {
                return;
            }
            running.add(this);
            try {
                execute();
            } finally {
                running.remove(this);
            }
        }

        private void execute() {
            if (!breaker.tryAcquire()) {
                settle(null, DatabaseErrors.of(DatabaseException.CIRCUIT_OPEN));
                return;
            }
            Connection acquired;
            try {
                acquired = provider.acquire();
            } catch (SQLException | RuntimeException failure) {
                breaker.onConnectionFailure();
                settle(null, DatabaseErrors.of(DatabaseException.UNAVAILABLE, failure));
                return;
            }
            connection = acquired;
            boolean broken = false;
            try {
                if (state.get() != RUNNING) {
                    breaker.onSuccess();
                    return;
                }
                T value = work.execute(acquired, this);
                breaker.onSuccess();
                settle(value, null);
            } catch (Throwable failure) {
                if (failure instanceof SQLException
                        && DatabaseErrors.isConnectionFailure((SQLException) failure)) {
                    breaker.onConnectionFailure();
                    broken = true;
                } else {
                    breaker.onSuccess();
                }
                settle(null, DatabaseErrors.translate(failure));
                if (failure instanceof Error) {
                    throw (Error) failure;
                }
            } finally {
                connection = null;
                provider.release(acquired, broken || aborted);
            }
        }

        private void settle(T value, Throwable failure) {
            if (state.compareAndSet(RUNNING, DONE) || state.compareAndSet(FINISHING, DONE)) {
                ScheduledFuture<?> timeout = timeoutTask;
                if (timeout != null) {
                    timeout.cancel(false);
                }
                if (failure == null) {
                    super.complete(value);
                } else {
                    super.completeExceptionally(failure);
                }
            }
        }

        private boolean abandon(Throwable failure) {
            if (state.compareAndSet(QUEUED, ABANDONED)) {
                executor.remove(this);
            } else if (state.compareAndSet(RUNNING, ABANDONED)) {
                aborted = true;
                Connection current = connection;
                if (current != null) {
                    provider.abort(current);
                }
            } else {
                return false;
            }
            ScheduledFuture<?> timeout = timeoutTask;
            if (timeout != null) {
                timeout.cancel(false);
            }
            if (failure instanceof CancellationException) {
                super.cancel(false);
            } else {
                super.completeExceptionally(failure);
            }
            return true;
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            return abandon(new CancellationException());
        }

        @Override
        public boolean complete(T value) {
            return false;
        }

        @Override
        public boolean completeExceptionally(Throwable failure) {
            return false;
        }
    }
}
