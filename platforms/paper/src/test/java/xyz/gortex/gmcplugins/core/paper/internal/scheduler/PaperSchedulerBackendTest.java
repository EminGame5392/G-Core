// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.RegionTarget;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendTaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerRequest;

class PaperSchedulerBackendTest {
    private final FakeMainThread main = new FakeMainThread();
    private final BoundedAsyncExecutor async =
            new BoundedAsyncExecutor(1, 4, 4, (message, error) -> { });
    private final Set<UUID> worlds = new HashSet<UUID>();
    private final Set<UUID> entities = new HashSet<UUID>();
    private final PaperSchedulerBackend backend = new PaperSchedulerBackend(main, async,
            new TargetPresence() {
                @Override public boolean worldLoaded(UUID worldId) { return worlds.contains(worldId); }
                @Override public boolean entityPresent(UUID entityId) { return entities.contains(entityId); }
            });

    @AfterEach
    void close() {
        async.close(Duration.ofSeconds(5));
    }

    @Test
    void globalRegionAndEntityRunOnServerThreadAfterRoundedDelay() {
        UUID world = UUID.randomUUID();
        UUID entity = UUID.randomUUID();
        worlds.add(world);
        entities.add(entity);
        List<String> runs = new ArrayList<String>();

        accepted(SchedulerRequest.once(TaskTarget.global(), Duration.ofMillis(120)), () -> runs.add("global"));
        assertEquals(3L, main.last().delay);
        accepted(SchedulerRequest.once(TaskTarget.region(RegionTarget.of(world, 10, -4)), Duration.ZERO),
                () -> runs.add("region"));
        accepted(SchedulerRequest.once(TaskTarget.entity(EntityTarget.of(entity)), Duration.ZERO),
                () -> runs.add("entity"));

        main.tick(1);
        assertEquals(java.util.Arrays.asList("region", "entity"), runs);
        main.tick(2);
        assertEquals("global", runs.get(2));
        assertEquals(0, main.pending());
    }

    @Test
    void missingWorldOrEntityIsUnavailable() {
        assertEquals(BackendScheduleResult.Status.UNAVAILABLE, backend.schedule(
                SchedulerRequest.once(TaskTarget.region(RegionTarget.of(UUID.randomUUID(), 0, 0)),
                        Duration.ZERO), () -> { }).status());
        assertEquals(BackendScheduleResult.Status.UNAVAILABLE, backend.schedule(
                SchedulerRequest.once(TaskTarget.entity(EntityTarget.of(UUID.randomUUID())),
                        Duration.ZERO), () -> { }).status());
        assertEquals(0, main.pending());
    }

    @Test
    void repeatingTaskUsesPeriodAndCancelsExactlyOnce() {
        int[] runs = new int[1];
        BackendTaskHandle handle = accepted(SchedulerRequest.repeating(
                TaskTarget.global(), Duration.ZERO, Duration.ofMillis(100)), () -> runs[0]++);
        assertEquals(2L, main.last().period);

        main.tick(5);
        assertEquals(3, runs[0]);
        assertTrue(handle.cancel());
        assertFalse(handle.cancel());
        main.tick(10);
        assertEquals(3, runs[0]);
    }

    @Test
    void disabledServerThreadMakesTargetUnavailable() {
        main.rejecting = true;

        assertEquals(BackendScheduleResult.Status.UNAVAILABLE, backend.schedule(
                SchedulerRequest.once(TaskTarget.global(), Duration.ZERO), () -> { }).status());
    }

    @Test
    void asyncTargetRunsOnBoundedExecutorNotServerThread() throws Exception {
        CountDownLatch ran = new CountDownLatch(1);
        String[] thread = new String[1];
        accepted(SchedulerRequest.once(TaskTarget.async(), Duration.ZERO), () -> {
            thread[0] = Thread.currentThread().getName();
            ran.countDown();
        });

        assertTrue(ran.await(5, TimeUnit.SECONDS));
        assertTrue(thread[0].startsWith("G-Core Async #"));
        assertEquals(0, main.pending());
    }

    @Test
    void exhaustedAsyncLimitIsUnavailable() {
        for (int index = 0; index < 4; index++) {
            accepted(SchedulerRequest.once(TaskTarget.async(), Duration.ofHours(1)), () -> { });
        }

        assertEquals(BackendScheduleResult.Status.UNAVAILABLE, backend.schedule(
                SchedulerRequest.once(TaskTarget.async(), Duration.ofHours(1)), () -> { }).status());
    }

    @Test
    void mainThreadExecutorRunsInlineOnlyOnServerThread() {
        MainThreadExecutor executor = new MainThreadExecutor(main);
        List<String> runs = new ArrayList<String>();

        executor.execute(() -> runs.add("inline"));
        main.primary = false;
        executor.execute(() -> runs.add("queued"));
        assertEquals(java.util.Collections.singletonList("inline"), runs);
        main.tick(1);
        assertEquals(java.util.Arrays.asList("inline", "queued"), runs);
    }

    private BackendTaskHandle accepted(SchedulerRequest request, Runnable task) {
        BackendScheduleResult result = backend.schedule(request, task);
        assertEquals(BackendScheduleResult.Status.ACCEPTED, result.status());
        return result.handle().get();
    }
}
