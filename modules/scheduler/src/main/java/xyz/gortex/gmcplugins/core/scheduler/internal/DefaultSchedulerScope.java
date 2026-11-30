// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.internal;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.RegionTarget;
import xyz.gortex.gmcplugins.core.scheduler.ScheduledTask;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.TaskDispatcher;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerRequest;

final class DefaultSchedulerScope implements SchedulerScope {
    private final String ownerId;
    private final SchedulerBackend backend;
    private final Consumer<GCoreProblem> diagnostics;
    private final Consumer<DefaultSchedulerScope> closeListener;
    private final ConcurrentHashMap<DefaultTaskHandle, Boolean> handles =
            new ConcurrentHashMap<DefaultTaskHandle, Boolean>();
    private final AtomicBoolean closed = new AtomicBoolean();

    DefaultSchedulerScope(
            String ownerId,
            SchedulerBackend backend,
            Consumer<GCoreProblem> diagnostics,
            Consumer<DefaultSchedulerScope> closeListener) {
        this.ownerId = ownerId;
        this.backend = backend;
        this.diagnostics = diagnostics;
        this.closeListener = closeListener;
    }

    @Override public String ownerId() { return ownerId; }
    @Override public TaskDispatcher global() { return dispatcher(TaskTarget.global()); }
    @Override public TaskDispatcher async() { return dispatcher(TaskTarget.async()); }
    @Override public TaskDispatcher region(RegionTarget target) {
        return dispatcher(TaskTarget.region(target));
    }
    @Override public TaskDispatcher entity(EntityTarget target) {
        return dispatcher(TaskTarget.entity(target));
    }
    @Override public boolean closed() { return closed.get(); }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        for (DefaultTaskHandle handle : new ArrayList<DefaultTaskHandle>(handles.keySet())) {
            handle.cancel();
        }
        handles.clear();
        closeListener.accept(this);
    }

    private TaskDispatcher dispatcher(TaskTarget target) {
        return new Dispatcher(Objects.requireNonNull(target, "target"));
    }

    private TaskHandle submit(
            TaskTarget target, Duration delay, Duration interval, ScheduledTask task) {
        Objects.requireNonNull(task, "task");
        SchedulerRequest request = interval == null
                ? SchedulerRequest.once(target, delay)
                : SchedulerRequest.repeating(target, delay, interval);
        if (closed.get()) return DefaultTaskHandle.rejected(target, problem(
                "SCHEDULER_SCOPE_CLOSED", "gcore.error.scheduler.scope-closed"));
        DefaultTaskHandle handle = new DefaultTaskHandle(
                target, interval != null, task, diagnostics);
        handle.onTerminal(() -> handles.remove(handle));
        handles.put(handle, Boolean.TRUE);
        if (closed.get()) {
            handle.cancel();
            return DefaultTaskHandle.rejected(target, problem(
                    "SCHEDULER_SCOPE_CLOSED", "gcore.error.scheduler.scope-closed"));
        }
        BackendScheduleResult result;
        try {
            result = Objects.requireNonNull(backend.schedule(request, handle::run), "backend result");
        } catch (RuntimeException error) {
            result = BackendScheduleResult.rejected();
        }
        if (result.status() != BackendScheduleResult.Status.ACCEPTED) {
            handle.reject(problem("SCHEDULER_TARGET_UNAVAILABLE",
                    "gcore.error.scheduler.target-unavailable"));
            return handle;
        }
        handle.bind(result.handle().get());
        return handle;
    }

    private static GCoreProblem problem(String code, String messageKey) {
        return GCoreProblem.of(code, messageKey);
    }

    private final class Dispatcher implements TaskDispatcher {
        private final TaskTarget target;
        private Dispatcher(TaskTarget target) { this.target = target; }
        @Override public TaskTarget target() { return target; }
        @Override public TaskHandle execute(ScheduledTask task) {
            return submit(target, Duration.ZERO, null, task);
        }
        @Override public TaskHandle schedule(Duration delay, ScheduledTask task) {
            return submit(target, delay, null, task);
        }
        @Override public TaskHandle repeat(
                Duration initialDelay, Duration interval, ScheduledTask task) {
            return submit(target, initialDelay, interval, task);
        }
    }
}
