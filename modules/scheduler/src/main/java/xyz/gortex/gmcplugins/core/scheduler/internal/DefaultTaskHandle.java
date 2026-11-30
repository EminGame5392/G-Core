// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.internal;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.ScheduledTask;
import xyz.gortex.gmcplugins.core.scheduler.TaskExecution;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskStatus;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendTaskHandle;

final class DefaultTaskHandle implements TaskHandle, TaskExecution {
    private final UUID id = UUID.randomUUID();
    private final TaskTarget target;
    private final boolean repeating;
    private final ScheduledTask task;
    private final Consumer<GCoreProblem> diagnostics;
    private final AtomicReference<TaskStatus> status =
            new AtomicReference<TaskStatus>(TaskStatus.SCHEDULED);
    private final AtomicReference<GCoreProblem> problem = new AtomicReference<GCoreProblem>();
    private final AtomicBoolean cancellationRequested = new AtomicBoolean();
    private final AtomicBoolean releaseRequested = new AtomicBoolean();
    private final AtomicBoolean backendReleased = new AtomicBoolean();
    private volatile BackendTaskHandle backendHandle;
    private volatile Runnable terminalListener = () -> { };

    DefaultTaskHandle(
            TaskTarget target,
            boolean repeating,
            ScheduledTask task,
            Consumer<GCoreProblem> diagnostics) {
        this.target = Objects.requireNonNull(target, "target");
        this.repeating = repeating;
        this.task = Objects.requireNonNull(task, "task");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    static DefaultTaskHandle rejected(TaskTarget target, GCoreProblem problem) {
        DefaultTaskHandle handle = new DefaultTaskHandle(
                target, false, execution -> { }, ignored -> { });
        handle.problem.set(Objects.requireNonNull(problem, "problem"));
        handle.status.set(TaskStatus.REJECTED);
        return handle;
    }

    void onTerminal(Runnable listener) {
        terminalListener = Objects.requireNonNull(listener, "listener");
    }

    void bind(BackendTaskHandle handle) {
        backendHandle = Objects.requireNonNull(handle, "handle");
        if (cancellationRequested.get() || releaseRequested.get()) releaseBackend();
    }

    void reject(GCoreProblem failure) {
        GCoreProblem checkedFailure = Objects.requireNonNull(failure, "failure");
        if (!status.compareAndSet(TaskStatus.SCHEDULED, TaskStatus.REJECTED)) return;
        problem.set(checkedFailure);
        terminal();
    }

    void run() {
        if (!status.compareAndSet(TaskStatus.SCHEDULED, TaskStatus.RUNNING)) return;
        try {
            task.run(this);
        } catch (Exception | LinkageError error) {
            if (!status.compareAndSet(TaskStatus.RUNNING, TaskStatus.FAILED)) return;
            GCoreProblem failure = GCoreProblem.of(
                    "SCHEDULER_TASK_FAILED", "gcore.error.scheduler.task-failed")
                    .withCorrelationId(UUID.randomUUID().toString());
            problem.set(failure);
            if (repeating) {
                releaseRequested.set(true);
                releaseBackend();
            }
            try {
                diagnostics.accept(failure);
            } catch (RuntimeException ignored) {
            }
            terminal();
            return;
        }
        if (cancellationRequested.get()) {
            if (status.compareAndSet(TaskStatus.RUNNING, TaskStatus.CANCELLED)) terminal();
        } else if (repeating) {
            status.compareAndSet(TaskStatus.RUNNING, TaskStatus.SCHEDULED);
        } else if (status.compareAndSet(TaskStatus.RUNNING, TaskStatus.COMPLETED)) {
            terminal();
        }
    }

    @Override public UUID id() { return id; }
    @Override public TaskTarget target() { return target; }
    @Override public TaskStatus status() { return status.get(); }
    @Override public Optional<GCoreProblem> problem() { return Optional.ofNullable(problem.get()); }
    @Override public boolean cancellationRequested() { return cancellationRequested.get(); }

    @Override
    public boolean cancel() {
        while (true) {
            TaskStatus current = status.get();
            if (terminal(current)) return false;
            cancellationRequested.set(true);
            if (status.compareAndSet(current, TaskStatus.CANCELLED)) {
                releaseBackend();
                terminal();
                return true;
            }
        }
    }

    private void terminal() { terminalListener.run(); }

    private void releaseBackend() {
        BackendTaskHandle backend = backendHandle;
        if (backend == null || !backendReleased.compareAndSet(false, true)) return;
        try {
            backend.cancel();
        } catch (RuntimeException | LinkageError ignored) {
        }
    }

    private static boolean terminal(TaskStatus value) {
        return value == TaskStatus.COMPLETED || value == TaskStatus.CANCELLED
                || value == TaskStatus.FAILED || value == TaskStatus.REJECTED;
    }
}
