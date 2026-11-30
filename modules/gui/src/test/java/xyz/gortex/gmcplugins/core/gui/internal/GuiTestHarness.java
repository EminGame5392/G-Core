// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import xyz.gortex.gmcplugins.core.gui.GuiAction;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;
import xyz.gortex.gmcplugins.core.gui.GuiCloseHandler;
import xyz.gortex.gmcplugins.core.gui.GuiCloseReason;
import xyz.gortex.gmcplugins.core.gui.GuiDragHandler;
import xyz.gortex.gmcplugins.core.gui.GuiElement;
import xyz.gortex.gmcplugins.core.gui.GuiScreen;
import xyz.gortex.gmcplugins.core.gui.ItemModel;
import xyz.gortex.gmcplugins.core.localization.LocalizedMessage;
import xyz.gortex.gmcplugins.core.localization.MessageArguments;
import xyz.gortex.gmcplugins.core.localization.MessageKey;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.scheduler.EntityTarget;
import xyz.gortex.gmcplugins.core.scheduler.RegionTarget;
import xyz.gortex.gmcplugins.core.scheduler.ScheduledTask;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;
import xyz.gortex.gmcplugins.core.scheduler.TaskDispatcher;
import xyz.gortex.gmcplugins.core.scheduler.TaskExecution;
import xyz.gortex.gmcplugins.core.scheduler.TaskHandle;
import xyz.gortex.gmcplugins.core.scheduler.TaskStatus;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendResult;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendSession;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClick;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClose;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformDrag;
import xyz.gortex.gmcplugins.core.gui.spi.GuiView;

final class GuiTestHarness {
    private GuiTestHarness() {
    }

    static GuiScreen screen(
            String id, GuiAction action, GuiDragHandler dragHandler, GuiCloseHandler closeHandler) {
        GuiElement element = GuiElement.of(
                ItemModel.of(
                        "minecraft:stone",
                        1,
                        message("item." + id),
                        Collections.emptyList(),
                        false,
                        null),
                action);
        return GuiScreen.of(
                id,
                9,
                message("title." + id),
                Collections.singletonMap(Integer.valueOf(0), element),
                dragHandler,
                closeHandler);
    }

    static GuiScreen screen(String id) {
        return screen(id, null, null, null);
    }

    private static LocalizedMessage message(String value) {
        return LocalizedMessage.of(
                MessageKey.of("g-test", value), MessageArguments.empty());
    }

    static final class QueuedExecutor implements Executor {
        private final Deque<Runnable> tasks = new ArrayDeque<Runnable>();
        boolean reject;

        @Override public void execute(Runnable command) {
            if (reject) throw new IllegalStateException("executor rejected task");
            tasks.addLast(command);
        }

        void runAll() {
            while (!tasks.isEmpty()) tasks.removeFirst().run();
        }
    }

    static final class FakeSchedulerService implements SchedulerService {
        private final Deque<Entry> tasks = new ArrayDeque<Entry>();
        private final List<TaskTarget> submittedTargets = new ArrayList<TaskTarget>();
        boolean rejectSubmissions;
        boolean throwOnSubmit;

        private final List<Scope> scopes = new ArrayList<Scope>();

        @Override public SchedulerScope openScope(String ownerId) {
            Scope scope = new Scope(ownerId);
            scopes.add(scope);
            return scope;
        }

        void closeAll() {
            for (Scope scope : new ArrayList<Scope>(scopes)) scope.close();
        }

        int pendingTasks() {
            int count = 0;
            for (Entry entry : tasks) {
                if (entry.handle.status == TaskStatus.SCHEDULED) count++;
            }
            return count;
        }

        void runAll() {
            while (!tasks.isEmpty()) {
                Entry entry = tasks.removeFirst();
                if (entry.handle.status == TaskStatus.CANCELLED) continue;
                entry.handle.status = TaskStatus.RUNNING;
                try {
                    entry.task.run(new TaskExecution() {
                        @Override public TaskTarget target() { return entry.target; }
                        @Override public boolean cancellationRequested() { return false; }
                    });
                    entry.handle.status = TaskStatus.COMPLETED;
                } catch (Exception failure) {
                    entry.handle.status = TaskStatus.FAILED;
                }
            }
        }

        List<TaskTarget> submittedTargets() {
            return submittedTargets;
        }

        private final class Scope implements SchedulerScope {
            private final String ownerId;
            private final List<FakeTaskHandle> handles = new ArrayList<FakeTaskHandle>();
            private boolean closed;

            private Scope(String ownerId) { this.ownerId = ownerId; }
            @Override public String ownerId() { return ownerId; }
            @Override public TaskDispatcher global() { return dispatcher(TaskTarget.global()); }
            @Override public TaskDispatcher region(RegionTarget target) {
                return dispatcher(TaskTarget.region(target));
            }
            @Override public TaskDispatcher entity(EntityTarget target) {
                return dispatcher(TaskTarget.entity(target));
            }
            @Override public TaskDispatcher async() { return dispatcher(TaskTarget.async()); }
            @Override public boolean closed() { return closed; }
            @Override public void close() {
                closed = true;
                for (FakeTaskHandle handle : handles) handle.cancel();
            }

            private TaskDispatcher dispatcher(TaskTarget target) {
                return new TaskDispatcher() {
                    @Override public TaskTarget target() { return target; }
                    @Override public TaskHandle execute(ScheduledTask task) {
                        return submit(target, task);
                    }
                    @Override public TaskHandle schedule(Duration delay, ScheduledTask task) {
                        return submit(target, task);
                    }
                    @Override public TaskHandle repeat(
                            Duration initialDelay, Duration interval, ScheduledTask task) {
                        return submit(target, task);
                    }
                };
            }

            private TaskHandle submit(TaskTarget target, ScheduledTask task) {
                if (throwOnSubmit) throw new IllegalStateException("scheduler unavailable");
                FakeTaskHandle handle = new FakeTaskHandle(target);
                handles.add(handle);
                if (closed || rejectSubmissions) {
                    handle.status = TaskStatus.REJECTED;
                    return handle;
                }
                submittedTargets.add(target);
                tasks.addLast(new Entry(target, task, handle));
                return handle;
            }
        }

        private static final class Entry {
            private final TaskTarget target;
            private final ScheduledTask task;
            private final FakeTaskHandle handle;

            private Entry(TaskTarget target, ScheduledTask task, FakeTaskHandle handle) {
                this.target = target;
                this.task = task;
                this.handle = handle;
            }
        }

        private static final class FakeTaskHandle implements TaskHandle {
            private final UUID id = UUID.randomUUID();
            private final TaskTarget target;
            private TaskStatus status = TaskStatus.SCHEDULED;

            private FakeTaskHandle(TaskTarget target) { this.target = target; }
            @Override public UUID id() { return id; }
            @Override public TaskTarget target() { return target; }
            @Override public TaskStatus status() { return status; }
            @Override public Optional<GCoreProblem> problem() { return Optional.empty(); }
            @Override public boolean cancel() {
                if (status != TaskStatus.SCHEDULED && status != TaskStatus.RUNNING) return false;
                status = TaskStatus.CANCELLED;
                return true;
            }
        }
    }

    static final class FakeGuiBackend implements GuiBackend {
        private final List<FakeBackendSession> sessions = new ArrayList<FakeBackendSession>();
        boolean failOpen;
        boolean failRender;
        boolean throwOnOpen;
        boolean throwOnRender;
        boolean failClose;

        @Override public GuiBackendResult open(GuiView view, GuiEventSink eventSink) {
            if (throwOnOpen) throw new IllegalStateException("backend open failed");
            if (failOpen) return GuiBackendResult.failed();
            FakeBackendSession session = new FakeBackendSession(view, eventSink);
            sessions.add(session);
            return GuiBackendResult.opened(session);
        }

        FakeBackendSession session(int index) {
            return sessions.get(index);
        }

        final class FakeBackendSession implements GuiBackendSession {
            private GuiView view;
            private final GuiEventSink sink;
            private int renderCount;
            private int closeCount;

            private FakeBackendSession(GuiView view, GuiEventSink sink) {
                this.view = view;
                this.sink = sink;
            }

            @Override public GuiBackendResult render(GuiView replacement) {
                if (throwOnRender) throw new IllegalStateException("backend render failed");
                if (failRender) return GuiBackendResult.failed();
                view = replacement;
                renderCount++;
                return GuiBackendResult.applied();
            }

            @Override public GuiBackendResult close() {
                closeCount++;
                return failClose ? GuiBackendResult.failed() : GuiBackendResult.closed();
            }

            void click(int slot, GuiClickType type) {
                sink.click(GuiPlatformClick.cancelled(view.revision(), slot, type));
            }

            void drag(Integer... slots) {
                sink.drag(GuiPlatformDrag.cancelled(
                        view.revision(), new java.util.LinkedHashSet<Integer>(Arrays.asList(slots))));
            }

            void closeFromPlatform(GuiCloseReason reason) {
                sink.close(GuiPlatformClose.of(view.revision(), reason));
            }

            int renderCount() { return renderCount; }
            int closeCount() { return closeCount; }
        }
    }
}
