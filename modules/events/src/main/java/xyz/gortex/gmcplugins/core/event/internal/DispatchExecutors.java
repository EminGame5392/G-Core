// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import xyz.gortex.gmcplugins.core.event.EventDispatch;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskStatus;

/** Executors behind {@link EventDispatch}; shared by the event bus and messaging. */
public final class DispatchExecutors {
    private final Executor async;
    private final Executor global;

    private DispatchExecutors(Executor async, Executor global) {
        this.async = Objects.requireNonNull(async, "async");
        this.global = Objects.requireNonNull(global, "global");
    }

    public static DispatchExecutors of(Executor async, Executor global) {
        return new DispatchExecutors(async, global);
    }

    /**
     * Uses the scope's global dispatcher for {@link EventDispatch#GLOBAL}.
     *
     * @param async bounded worker executor
     * @param scheduler scope owned by the module
     * @return executors
     */
    public static DispatchExecutors of(Executor async, SchedulerScope scheduler) {
        Objects.requireNonNull(scheduler, "scheduler");
        return new DispatchExecutors(async, task -> {
            TaskHandle handle = scheduler.global().execute(execution -> task.run());
            TaskStatus status = handle.status();
            if (status == TaskStatus.REJECTED || status == TaskStatus.FAILED
                    || status == TaskStatus.CANCELLED) {
                throw new RejectedExecutionException("global dispatch " + status);
            }
        });
    }

    public Executor executor(EventDispatch dispatch) {
        return Objects.requireNonNull(dispatch, "dispatch") == EventDispatch.ASYNC ? async : global;
    }
}
