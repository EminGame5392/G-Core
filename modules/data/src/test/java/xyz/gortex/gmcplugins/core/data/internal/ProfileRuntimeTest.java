// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.data.DatabaseException;
import xyz.gortex.gmcplugins.core.data.DatabaseStatus;
import xyz.gortex.gmcplugins.core.data.SqlDialect;

class ProfileRuntimeTest {
    private final ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1);
    private final FakeJdbc jdbc = new FakeJdbc((sql, parameters) -> FakeJdbc.none());
    private final FakeJdbc.Provider provider = new FakeJdbc.Provider(jdbc.connection());

    @AfterEach
    void stopTimer() {
        timer.shutdownNow();
    }

    @Test
    void runsWorkAndIgnoresExternalCompletion() throws Exception {
        ProfileRuntime runtime = runtime(1, 4, provider);
        CompletableFuture<String> result = runtime.submit((connection, operation) -> {
            assertTrue(operation.tryFinish());
            return "ok";
        }, Duration.ofSeconds(5));
        assertEquals("ok", result.get(5, TimeUnit.SECONDS));
        assertFalse(result.complete("other"));
        assertFalse(result.completeExceptionally(new IllegalStateException()));
        assertFalse(result.cancel(true));
        assertEquals("ok", result.get());
        // The worker completes the future before it returns the connection to the pool.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!"release:false".equals(provider.events.get(provider.events.size() - 1))
                && System.nanoTime() < deadline) {
            Thread.sleep(1L);
        }
        assertEquals("release:false", provider.events.get(provider.events.size() - 1));
        assertEquals(DatabaseStatus.UP, runtime.health().status());
        assertEquals("p", runtime.name());
        assertTrue(runtime.close(Duration.ofSeconds(1)));
        assertTrue(provider.events.contains("close"));
    }

    @Test
    void rejectsWhenQueueIsFullAndCancelsQueuedWork() throws Exception {
        ProfileRuntime runtime = runtime(1, 1, provider);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Integer> blocking = runtime.submit((c, o) -> {
            started.countDown();
            await(release);
            return 1;
        }, null);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        AtomicBoolean ran = new AtomicBoolean();
        CompletableFuture<Integer> queued = runtime.submit((c, o) -> {
            ran.set(true);
            return 2;
        }, null);
        assertEquals(1, runtime.health().queuedOperations());
        assertCode(DatabaseException.QUEUE_FULL, runtime.submit((c, o) -> 3, null));

        assertTrue(queued.cancel(false));
        assertThrows(CancellationException.class, queued::join);
        assertEquals(0, runtime.health().queuedOperations());
        release.countDown();
        assertEquals(Integer.valueOf(1), blocking.get(5, TimeUnit.SECONDS));
        assertFalse(ran.get());
        runtime.close(Duration.ofSeconds(1));
    }

    @Test
    void timeoutAbortsRunningWorkAndForbidsCommit() throws Exception {
        ProfileRuntime runtime = runtime(1, 4, provider);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean mayCommit = new AtomicBoolean(true);
        CompletableFuture<Integer> result = runtime.submit((c, operation) -> {
            await(release);
            mayCommit.set(operation.tryFinish());
            return 1;
        }, Duration.ofMillis(100));
        assertCode(DatabaseException.TIMEOUT, result);
        release.countDown();
        runtime.close(Duration.ofSeconds(5));
        assertFalse(mayCommit.get());
        assertTrue(provider.events.contains("abort"));
        assertTrue(provider.events.contains("release:true"));
    }

    @Test
    void timeoutRemovesQueuedWorkAndCancelStopsRunningWork() throws Exception {
        ProfileRuntime runtime = runtime(1, 4, provider);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Integer> blocking = runtime.submit((c, o) -> {
            started.countDown();
            await(release);
            return 1;
        }, null);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        CompletableFuture<Integer> queued = runtime.submit((c, o) -> 2, Duration.ofMillis(50));
        assertCode(DatabaseException.TIMEOUT, queued);
        assertTrue(blocking.cancel(true));
        assertThrows(CancellationException.class, blocking::join);
        release.countDown();
        runtime.close(Duration.ofSeconds(5));
    }

    @Test
    void connectionFailuresOpenTheCircuitButSqlErrorsDoNot() throws Exception {
        AtomicInteger acquisitions = new AtomicInteger();
        ConnectionProvider failing = new FakeJdbc.Provider(jdbc.connection()) {
            @Override
            public Connection acquire() {
                acquisitions.incrementAndGet();
                throw new IllegalStateException("network down");
            }
        };
        ProfileRuntime runtime = runtime(1, 16, failing);
        for (int index = 0; index < CircuitBreaker.THRESHOLD; index++) {
            assertCode(DatabaseException.UNAVAILABLE, runtime.submit((c, o) -> 1, null));
        }
        assertEquals(DatabaseStatus.DOWN, runtime.health().status());
        assertCode(DatabaseException.CIRCUIT_OPEN, runtime.submit((c, o) -> 1, null));
        assertEquals(CircuitBreaker.THRESHOLD, acquisitions.get());
        runtime.close(Duration.ofSeconds(1));

        ProfileRuntime sql = runtime(1, 4, provider);
        CompletableFuture<Integer> syntax = sql.submit((c, o) -> {
            throw new SQLException("syntax", "42000", 1064);
        }, null);
        DatabaseException failure = assertCode(DatabaseException.SQL, syntax);
        assertEquals("42000", failure.problem().context().get("sqlState"));
        assertEquals("1064", failure.problem().context().get("vendorCode"));
        CompletableFuture<Integer> lost = sql.submit((c, o) -> {
            throw new SQLException("lost", "08006");
        }, null);
        assertCode(DatabaseException.UNAVAILABLE, lost);
        assertEquals(DatabaseStatus.DEGRADED, sql.health().status());
        IllegalArgumentException user = new IllegalArgumentException("user");
        CompletableFuture<Integer> runtimeFailure = sql.submit((c, o) -> {
            throw user;
        }, null);
        ExecutionException wrapped = assertThrows(ExecutionException.class,
                () -> runtimeFailure.get(5, TimeUnit.SECONDS));
        assertSame(user, wrapped.getCause());
        assertEquals(DatabaseStatus.UP, sql.health().status());
        sql.close(Duration.ofSeconds(1));
    }

    @Test
    void closeFailsQueuedWorkAndRejectsNewWork() throws Exception {
        ProfileRuntime runtime = runtime(1, 4, provider);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch never = new CountDownLatch(1);
        CompletableFuture<Integer> stuck = runtime.submit((c, o) -> {
            started.countDown();
            await(never);
            return 1;
        }, null);
        assertTrue(started.await(5, TimeUnit.SECONDS));
        CompletableFuture<Integer> queued = runtime.submit((c, o) -> 2, null);
        assertFalse(runtime.close(Duration.ofMillis(100)));
        assertCode(DatabaseException.CLOSED, queued);
        assertCode(DatabaseException.CLOSED, stuck);
        assertCode(DatabaseException.CLOSED, runtime.submit((c, o) -> 3, null));
    }

    @Test
    void errorsCompleteTheFutureAndPropagate() throws Exception {
        ProfileRuntime runtime = runtime(1, 4, provider);
        CompletableFuture<Integer> result = runtime.submit((c, o) -> {
            throw new AssertionError("boom");
        }, null);
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> result.get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof AssertionError);
        runtime.close(Duration.ofSeconds(1));
    }

    static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch timed out");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private ProfileRuntime runtime(int threads, int queue, ConnectionProvider value) {
        ProfileSettings settings = ProfileSettings.builder(SqlDialect.MYSQL).username("u")
                .poolMaxSize(threads).queueCapacity(queue).build();
        return new ProfileRuntime("p", settings, value, timer, System::nanoTime);
    }

    private static DatabaseException assertCode(String code, CompletableFuture<?> future) {
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> future.get(5, TimeUnit.SECONDS));
        assertTrue(failure.getCause() instanceof DatabaseException, failure.getCause().toString());
        DatabaseException database = (DatabaseException) failure.getCause();
        assertEquals(code, database.code());
        return database;
    }
}
