// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.integration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.core.gui.GuiClickType;
import xyz.gortex.gmcplugins.core.gui.internal.GuiModule;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendResult;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackendSession;
import xyz.gortex.gmcplugins.core.gui.spi.GuiEventSink;
import xyz.gortex.gmcplugins.core.gui.spi.GuiPlatformClick;
import xyz.gortex.gmcplugins.core.gui.spi.GuiView;
import xyz.gortex.gmcplugins.core.platform.GCoreBootstrap;
import xyz.gortex.gmcplugins.core.platform.PlatformContext;
import xyz.gortex.gmcplugins.core.platform.PlatformIdentity;
import xyz.gortex.gmcplugins.core.platform.PlatformLogger;
import xyz.gortex.gmcplugins.core.scheduler.TaskTarget;
import xyz.gortex.gmcplugins.core.scheduler.internal.SchedulerModule;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerRequest;

final class PhaseThreeHarness implements AutoCloseable {
    private final FakeSchedulerBackend scheduler = new FakeSchedulerBackend();
    private final FakeGuiBackend gui = new FakeGuiBackend();
    private final AtomicReference<GCoreApi> publication = new AtomicReference<GCoreApi>();
    private final GCoreBootstrap bootstrap;
    private final GCoreApi api;
    private boolean closed;

    private PhaseThreeHarness() {
        bootstrap = new GCoreBootstrap(
                platformContext(publication),
                Arrays.asList(
                        new SchedulerModule(scheduler, problem -> { }),
                        new GuiModule(gui, Runnable::run, problem -> { })));
        api = bootstrap.start();
    }

    static PhaseThreeHarness start() {
        return new PhaseThreeHarness();
    }

    GCoreApi api() { return api; }
    FakeSchedulerBackend scheduler() { return scheduler; }
    FakeGuiBackend gui() { return gui; }
    boolean published() { return publication.get() == api; }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        bootstrap.close();
    }

    private static PlatformContext platformContext(AtomicReference<GCoreApi> publication) {
        PlatformLogger logger = new PlatformLogger() {
            @Override public void info(String message) {
            }
            @Override public void warn(String message, Throwable cause) {
            }
            @Override public void error(String message, Throwable cause) {
            }
        };
        return PlatformContext.of(
                PlatformIdentity.of("phase-3-test", "1.0"),
                logger,
                api -> {
                    if (!publication.compareAndSet(null, api)) {
                        throw new IllegalStateException("G-Core API is already published");
                    }
                    return () -> publication.compareAndSet(api, null);
                });
    }

    static final class FakeSchedulerBackend implements SchedulerBackend {
        private final List<Entry> entries = new ArrayList<Entry>();

        @Override
        public BackendScheduleResult schedule(SchedulerRequest request, Runnable task) {
            Entry entry = new Entry(request, task);
            entries.add(entry);
            return BackendScheduleResult.accepted(() -> {
                if (entry.cancelled) return false;
                entry.cancelled = true;
                return true;
            });
        }

        boolean run(TaskTarget target) {
            Objects.requireNonNull(target, "target");
            for (int index = 0; index < entries.size(); index++) {
                Entry entry = entries.get(index);
                if (entry.cancelled) {
                    entries.remove(index--);
                    continue;
                }
                if (!entry.request.target().equals(target)) continue;
                if (!entry.request.interval().isPresent()) entries.remove(index);
                entry.task.run();
                return true;
            }
            return false;
        }

        void runAll(TaskTarget target) {
            int executions = 0;
            while (run(target)) {
                executions++;
                if (executions > 100) {
                    throw new IllegalStateException("Scheduler queue did not drain");
                }
            }
        }

        private static final class Entry {
            private final SchedulerRequest request;
            private final Runnable task;
            private boolean cancelled;

            private Entry(SchedulerRequest request, Runnable task) {
                this.request = request;
                this.task = task;
            }
        }
    }

    static final class FakeGuiBackend implements GuiBackend {
        private GuiView view;
        private GuiEventSink sink;
        private int closeCount;

        @Override
        public GuiBackendResult open(GuiView view, GuiEventSink eventSink) {
            this.view = Objects.requireNonNull(view, "view");
            sink = Objects.requireNonNull(eventSink, "eventSink");
            return GuiBackendResult.opened(new GuiBackendSession() {
                @Override public GuiBackendResult render(GuiView replacement) {
                    FakeGuiBackend.this.view = replacement;
                    return GuiBackendResult.applied();
                }
                @Override public GuiBackendResult close() {
                    closeCount++;
                    return GuiBackendResult.closed();
                }
            });
        }

        void click(int slot) {
            sink.click(GuiPlatformClick.cancelled(view.revision(), slot, GuiClickType.LEFT));
        }

        int closeCount() { return closeCount; }
    }
}
