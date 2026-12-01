// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class BoundedAsyncExecutorTest {
    private final List<String> failures = new CopyOnWriteArrayList<String>();
    private BoundedAsyncExecutor executor;

    @AfterEach
    void close() {
        if (executor != null) executor.close(Duration.ofSeconds(5));
    }

    @Test
    void fullQueueRejectsInsteadOfGrowing() throws Exception {
        executor = new BoundedAsyncExecutor(1, 1, 8, (message, error) -> failures.add(message));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            await(release);
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        executor.execute(() -> { });

        assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> { }));
        release.countDown();
    }

    @Test
    void acceptedSingleRunWaitsForQueueSpaceWithoutLosingItsRegistration() throws Exception {
        executor = new BoundedAsyncExecutor(1, 1, 1, (message, error) -> failures.add(message));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch timerAdvanced = new CountDownLatch(1);
        CountDownLatch ran = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            await(release);
        });
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            executor.execute(() -> { });
            executor.schedule(ran::countDown, Duration.ZERO, null);
            executor.timeout(timerAdvanced::countDown, 25);
            assertTrue(timerAdvanced.await(5, TimeUnit.SECONDS));
            assertEquals(1, executor.activeRegistrations());
            assertFalse(ran.await(1, TimeUnit.MILLISECONDS));
        } finally {
            release.countDown();
        }
        assertTrue(ran.await(5, TimeUnit.SECONDS));
        waitUntil(() -> executor.activeRegistrations() == 0);
    }

    @Test
    void registrationLimitIsEnforcedAndReleasedOnCancel() {
        executor = new BoundedAsyncExecutor(1, 4, 1, (message, error) -> failures.add(message));
        BoundedAsyncExecutor.Registration first =
                executor.schedule(() -> { }, Duration.ofHours(1), null);

        assertThrows(RejectedExecutionException.class,
                () -> executor.schedule(() -> { }, Duration.ofHours(1), null));
        assertTrue(first.cancel());
        assertFalse(first.cancel());
        assertEquals(0, executor.activeRegistrations());
        executor.schedule(() -> { }, Duration.ofHours(1), null).cancel();
    }

    @Test
    void repeatingTaskRunsUntilCancelledAndFailuresAreReported() throws Exception {
        executor = new BoundedAsyncExecutor(2, 4, 4, (message, error) -> failures.add(message));
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch three = new CountDownLatch(3);
        BoundedAsyncExecutor.Registration registration = executor.schedule(() -> {
            runs.incrementAndGet();
            three.countDown();
            throw new IllegalStateException("boom");
        }, Duration.ZERO, Duration.ofMillis(5));

        assertTrue(three.await(5, TimeUnit.SECONDS));
        assertTrue(registration.cancel());
        int afterCancel = runs.get();
        Thread.sleep(50L);
        assertTrue(runs.get() <= afterCancel + 1);
        assertTrue(failures.contains("G-Core async task failed"));
        assertEquals(0, executor.activeRegistrations());
    }

    @Test
    void singleRunReleasesRegistrationAndClosedExecutorRejects() throws Exception {
        executor = new BoundedAsyncExecutor(1, 4, 4, (message, error) -> failures.add(message));
        CountDownLatch ran = new CountDownLatch(1);
        executor.schedule(ran::countDown, Duration.ofMillis(1), null);
        assertTrue(ran.await(5, TimeUnit.SECONDS));
        waitUntil(() -> executor.activeRegistrations() == 0);
        CountDownLatch timedOut = new CountDownLatch(1);
        executor.timeout(timedOut::countDown, 1L);
        assertTrue(timedOut.await(5, TimeUnit.SECONDS));

        BoundedAsyncExecutor.Registration delayed = executor.schedule(() -> { }, Duration.ofHours(1), null);
        assertTrue(executor.close(Duration.ofSeconds(5)));
        assertFalse(delayed.cancel());
        assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> { }));
        assertThrows(RejectedExecutionException.class,
                () -> executor.schedule(() -> { }, Duration.ZERO, null));
        assertEquals(0, executor.activeRegistrations());
        executor = null;
    }

    @Test
    void invalidLimitsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new BoundedAsyncExecutor(0, 1, 1, (message, error) -> { }));
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) throw new AssertionError("condition not met");
            Thread.sleep(5L);
        }
    }
}
