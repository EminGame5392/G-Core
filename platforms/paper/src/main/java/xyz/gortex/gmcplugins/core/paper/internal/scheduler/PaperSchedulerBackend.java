// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerRequest;

/**
 * Paper 1.16.5 has one server thread: global, region and entity work runs there, async
 * work runs on the G-Core bounded executor. Region and entity targets are checked when
 * the task is scheduled; a task that later outlives its entity still runs on the server
 * thread, so consumer code observes a missing entity instead of a task that never ends.
 */
public final class PaperSchedulerBackend implements SchedulerBackend {
    private final MainThread mainThread;
    private final BoundedAsyncExecutor async;
    private final TargetPresence presence;

    public PaperSchedulerBackend(
            MainThread mainThread, BoundedAsyncExecutor async, TargetPresence presence) {
        this.mainThread = Objects.requireNonNull(mainThread, "mainThread");
        this.async = Objects.requireNonNull(async, "async");
        this.presence = Objects.requireNonNull(presence, "presence");
    }

    @Override
    public BackendScheduleResult schedule(SchedulerRequest request, Runnable task) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(task, "task");
        TaskTarget target = request.target();
        try {
            switch (target.type()) {
                case ASYNC:
                    BoundedAsyncExecutor.Registration registration = async.schedule(
                            task, request.delay(), request.interval().orElse(null));
                    return BackendScheduleResult.accepted(registration::cancel);
                case REGION:
                    if (!presence.worldLoaded(target.region().get().worldId())) {
                        return BackendScheduleResult.unavailable();
                    }
                    return onMainThread(request, task);
                case ENTITY:
                    if (!presence.entityPresent(target.entity().get().entityId())) {
                        return BackendScheduleResult.unavailable();
                    }
                    return onMainThread(request, task);
                case GLOBAL:
                default:
                    return onMainThread(request, task);
            }
        } catch (RejectedExecutionException closedOrFull) {
            return BackendScheduleResult.unavailable();
        }
    }

    private BackendScheduleResult onMainThread(SchedulerRequest request, Runnable task) {
        long delay = Ticks.delay(request.delay());
        MainThread.Cancellation cancellation = request.interval().isPresent()
                ? mainThread.runRepeating(task, delay, Ticks.period(request.interval().get()))
                : mainThread.runLater(task, delay);
        AtomicBoolean cancelled = new AtomicBoolean();
        return BackendScheduleResult.accepted(() -> {
            if (!cancelled.compareAndSet(false, true)) return false;
            cancellation.cancel();
            return true;
        });
    }
}
