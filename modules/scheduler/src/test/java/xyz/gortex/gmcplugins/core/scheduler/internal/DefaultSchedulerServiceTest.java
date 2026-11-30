// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.RegionTarget;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskStatus;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendTaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerRequest;

class DefaultSchedulerServiceTest {
    @Test
    void closingScopeCancelsRepeatingTaskAndRejectsNewWork() {
        FakeBackend backend = new FakeBackend();
        DefaultSchedulerService service = service(backend, new ArrayList<GCoreProblem>());
        SchedulerScope scope = service.openScope("g-test");
        TaskHandle repeating = scope.global().repeat(
                Duration.ZERO, Duration.ofSeconds(1), execution -> { });

        scope.close();

        assertEquals(TaskStatus.CANCELLED, repeating.status());
        assertTrue(backend.entries.get(0).cancelled);
        TaskHandle rejected = scope.global().execute(execution -> { });
        assertEquals(TaskStatus.REJECTED, rejected.status());
        assertEquals("SCHEDULER_SCOPE_CLOSED", rejected.problem().get().code());
    }

    @Test
    void callbacksRunWithTheirExactOwnershipTarget() {
        FakeBackend backend = new FakeBackend();
        DefaultSchedulerService service = service(backend, new ArrayList<GCoreProblem>());
        SchedulerScope scope = service.openScope("g-test");
        RegionTarget region = RegionTarget.of(UUID.randomUUID(), 10, 20);
        EntityTarget entity = EntityTarget.of(UUID.randomUUID());
        List<TaskTarget> observed = new ArrayList<TaskTarget>();

        TaskHandle regionTask = scope.region(region).execute(execution -> observed.add(execution.target()));
        TaskHandle entityTask = scope.entity(entity).execute(execution -> observed.add(execution.target()));
        backend.run(0);
        backend.run(1);

        assertEquals(TaskStatus.COMPLETED, regionTask.status());
        assertEquals(TaskStatus.COMPLETED, entityTask.status());
        assertEquals(TaskTarget.region(region), observed.get(0));
        assertEquals(TaskTarget.entity(entity), observed.get(1));
    }

    @Test
    void callbackFailureIsContainedAndDiagnosed() {
        FakeBackend backend = new FakeBackend();
        List<GCoreProblem> diagnostics = new ArrayList<GCoreProblem>();
        DefaultSchedulerService service = service(backend, diagnostics);
        TaskHandle handle = service.openScope("g-test").async().execute(execution -> {
            throw new IllegalStateException("boom");
        });

        backend.run(0);

        assertEquals(TaskStatus.FAILED, handle.status());
        assertEquals("SCHEDULER_TASK_FAILED", handle.problem().get().code());
        assertTrue(handle.problem().get().correlationId().isPresent());
        assertEquals(1, diagnostics.size());
    }

    @Test
    void failedRepeatingTaskReleasesBackendRegistration() {
        FakeBackend backend = new FakeBackend();
        List<GCoreProblem> diagnostics = new ArrayList<GCoreProblem>();
        AtomicInteger runs = new AtomicInteger();
        SchedulerScope scope = service(backend, diagnostics).openScope("g-test");
        TaskHandle handle = scope.global().repeat(
                Duration.ZERO, Duration.ofSeconds(1), execution -> {
                    runs.incrementAndGet();
                    throw new IllegalStateException("boom");
                });

        backend.run(0);
        backend.run(0);

        assertEquals(TaskStatus.FAILED, handle.status());
        assertEquals(1, runs.get());
        assertEquals(1, diagnostics.size());
        assertTrue(backend.entries.get(0).cancelled);
        assertEquals(1, backend.entries.get(0).cancellations);
        scope.close();
        assertEquals(1, backend.entries.get(0).cancellations);
    }

    @Test
    void repeatingTaskFailingBeforeBindReleasesRegistration() {
        AtomicInteger cancellations = new AtomicInteger();
        List<GCoreProblem> diagnostics = new ArrayList<GCoreProblem>();
        SchedulerBackend backend = (request, task) -> {
            task.run();
            return BackendScheduleResult.accepted(() -> {
                cancellations.incrementAndGet();
                return true;
            });
        };
        TaskHandle handle = new DefaultSchedulerService(backend, diagnostics::add)
                .openScope("g-test").global().repeat(
                        Duration.ZERO, Duration.ofSeconds(1), execution -> {
                            throw new IllegalStateException("boom");
                        });

        assertEquals(TaskStatus.FAILED, handle.status());
        assertEquals(1, diagnostics.size());
        assertEquals(1, cancellations.get());
    }

    @Test
    void cancellationRacingBindCancelsBackendOnce() {
        AtomicInteger cancellations = new AtomicInteger();
        AtomicReference<TaskHandle> self = new AtomicReference<TaskHandle>();
        AtomicReference<SchedulerScope> scopeReference = new AtomicReference<SchedulerScope>();
        SchedulerBackend backend = (request, task) -> {
            scopeReference.get().close();
            return BackendScheduleResult.accepted(() -> {
                cancellations.incrementAndGet();
                return true;
            });
        };
        SchedulerScope scope = new DefaultSchedulerService(backend, problem -> { })
                .openScope("g-test");
        scopeReference.set(scope);

        self.set(scope.global().repeat(Duration.ZERO, Duration.ofSeconds(1), execution -> { }));

        assertEquals(TaskStatus.CANCELLED, self.get().status());
        assertEquals(1, cancellations.get());
    }

    @Test
    void unavailableTargetFailsWithoutRunningTask() {
        FakeBackend backend = new FakeBackend();
        backend.available = false;
        DefaultSchedulerService service = service(backend, new ArrayList<GCoreProblem>());
        TaskHandle handle = service.openScope("g-test").global().execute(execution -> { });

        assertEquals(TaskStatus.REJECTED, handle.status());
        assertEquals("SCHEDULER_TARGET_UNAVAILABLE", handle.problem().get().code());
        assertFalse(handle.cancel());
    }

    @Test
    void repeatingTaskReturnsToScheduledUntilCancelled() {
        FakeBackend backend = new FakeBackend();
        DefaultSchedulerService service = service(backend, new ArrayList<GCoreProblem>());
        TaskHandle handle = service.openScope("g-test").global().repeat(
                Duration.ofMillis(5), Duration.ofMillis(10), execution -> { });

        backend.run(0);

        assertEquals(TaskStatus.SCHEDULED, handle.status());
        assertTrue(handle.cancel());
        assertEquals(TaskStatus.CANCELLED, handle.status());
        assertFalse(handle.cancel());
        assertEquals(Duration.ofMillis(5), backend.entries.get(0).request.delay());
        assertEquals(Duration.ofMillis(10), backend.entries.get(0).request.interval().get());
    }

    @Test
    void serviceCloseClosesScopesAndValidationFailsEarly() {
        FakeBackend backend = new FakeBackend();
        DefaultSchedulerService service = service(backend, new ArrayList<GCoreProblem>());
        SchedulerScope scope = service.openScope("g-test");
        TaskHandle completed = scope.global().execute(execution -> { });
        backend.run(0);
        assertEquals(TaskStatus.COMPLETED, completed.status());
        assertFalse(completed.cancel());

        assertThrows(IllegalArgumentException.class, () -> service.openScope("G-Test"));
        assertThrows(IllegalArgumentException.class,
                () -> scope.global().schedule(Duration.ofMillis(-1), execution -> { }));
        assertThrows(IllegalArgumentException.class,
                () -> scope.global().repeat(Duration.ZERO, Duration.ZERO, execution -> { }));

        service.close();
        service.close();
        assertTrue(scope.closed());
        assertThrows(IllegalStateException.class, () -> service.openScope("g-other"));
    }

    @Test
    void dispatcherMetadataAndBackendExceptionRemainContained() {
        FakeBackend backend = new FakeBackend();
        DefaultSchedulerService service = service(backend, new ArrayList<GCoreProblem>());
        SchedulerScope scope = service.openScope("g-test");
        assertEquals("g-test", scope.ownerId());
        assertEquals(TaskTarget.global(), scope.global().target());
        TaskHandle delayed = scope.global().schedule(Duration.ofMillis(2), execution -> {
            assertFalse(execution.cancellationRequested());
        });
        assertTrue(delayed.id() != null);
        backend.run(0);
        assertEquals(TaskStatus.COMPLETED, delayed.status());

        backend.throwOnSchedule = true;
        TaskHandle rejected = scope.async().execute(execution -> { });
        assertEquals(TaskStatus.REJECTED, rejected.status());
        assertEquals("SCHEDULER_TARGET_UNAVAILABLE", rejected.problem().get().code());
    }

    @Test
    void diagnosticFailureCannotEscapeTaskBoundary() {
        FakeBackend backend = new FakeBackend();
        DefaultSchedulerService service = new DefaultSchedulerService(backend, problem -> {
            throw new IllegalStateException("diagnostic unavailable");
        });
        TaskHandle handle = service.openScope("g-test").async().execute(execution -> {
            throw new IllegalStateException("task failed");
        });

        backend.run(0);

        assertEquals(TaskStatus.FAILED, handle.status());
    }

    @Test
    void closingScopeWhileBackendSchedulesKeepsCancellationTerminal() {
        AtomicReference<SchedulerScope> scopeReference = new AtomicReference<SchedulerScope>();
        SchedulerBackend backend = (request, task) -> {
            scopeReference.get().close();
            return BackendScheduleResult.rejected();
        };
        DefaultSchedulerService service = new DefaultSchedulerService(backend, problem -> { });
        SchedulerScope scope = service.openScope("g-test");
        scopeReference.set(scope);

        TaskHandle handle = scope.global().execute(execution -> { });

        assertEquals(TaskStatus.CANCELLED, handle.status());
        assertFalse(handle.cancel());
    }

    @Test
    void cancellationWhileTaskFailsRemainsTerminal() throws InterruptedException {
        FakeBackend backend = new FakeBackend();
        List<GCoreProblem> diagnostics = new ArrayList<GCoreProblem>();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        TaskHandle handle = service(backend, diagnostics).openScope("g-test")
                .async().execute(execution -> {
                    started.countDown();
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test task timed out");
                    }
                    throw new IllegalStateException("task failed after cancellation");
                });
        Thread callback = new Thread(() -> backend.run(0));
        callback.start();

        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertTrue(handle.cancel());
        release.countDown();
        callback.join(5000);

        assertFalse(callback.isAlive());
        assertEquals(TaskStatus.CANCELLED, handle.status());
        assertFalse(handle.problem().isPresent());
        assertTrue(diagnostics.isEmpty());
    }

    @Test
    void backendCancellationFailureStaysInsideTaskBoundary() {
        SchedulerBackend backend = (request, task) -> BackendScheduleResult.accepted(() -> {
            throw new IllegalStateException("platform cancellation failed");
        });
        DefaultSchedulerService service = new DefaultSchedulerService(backend, problem -> { });
        TaskHandle handle = service.openScope("g-test").global().execute(execution -> { });

        assertTrue(handle.cancel());
        assertEquals(TaskStatus.CANCELLED, handle.status());
    }

    private static DefaultSchedulerService service(
            FakeBackend backend, List<GCoreProblem> diagnostics) {
        return new DefaultSchedulerService(backend, diagnostics::add);
    }

    private static final class FakeBackend implements SchedulerBackend {
        private final List<Entry> entries = new ArrayList<Entry>();
        private boolean available = true;
        private boolean throwOnSchedule;

        @Override
        public BackendScheduleResult schedule(SchedulerRequest request, Runnable task) {
            if (throwOnSchedule) throw new IllegalStateException("backend unavailable");
            if (!available) return BackendScheduleResult.unavailable();
            Entry entry = new Entry(request, task);
            entries.add(entry);
            BackendTaskHandle handle = () -> {
                entry.cancellations++;
                if (entry.cancelled) return false;
                entry.cancelled = true;
                return true;
            };
            return BackendScheduleResult.accepted(handle);
        }

        private void run(int index) {
            Entry entry = entries.get(index);
            if (!entry.cancelled) entry.task.run();
        }
    }

    private static final class Entry {
        private final SchedulerRequest request;
        private final Runnable task;
        private boolean cancelled;
        private int cancellations;

        private Entry(SchedulerRequest request, Runnable task) {
            this.request = request;
            this.task = task;
        }
    }
}
