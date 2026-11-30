// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event.internal;

import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDependency;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

/** Publishes {@link GCoreServiceKeys#EVENTS}; requires the scheduler for global dispatch. */
public final class EventsModule implements GCoreModule {
    /** Module id; messaging depends on it. */
    public static final ModuleId ID = ModuleId.of("g-core-events");

    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ID, ModuleVersion.parse("1.0.0"),
            Collections.singletonList(ModuleDependency.required(
                    ModuleId.of("g-core-scheduler"),
                    ModuleVersion.parse("1.0.0"),
                    ModuleVersion.parse("2.0.0"))));

    private final Executor async;
    private final Consumer<GCoreProblem> diagnostics;
    private ModuleContext context;
    private SchedulerScope scheduler;
    private DefaultEventBus bus;

    public EventsModule(Executor async, Consumer<GCoreProblem> diagnostics) {
        this.async = Objects.requireNonNull(async, "async");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void initialize(ModuleContext value) {
        if (context != null) {
            throw new IllegalStateException("Events module is initialized");
        }
        context = Objects.requireNonNull(value, "context");
    }

    @Override
    public void start() {
        if (context == null || bus != null) {
            throw new IllegalStateException("Events module cannot be started");
        }
        SchedulerService service = context.services().find(GCoreServiceKeys.SCHEDULER)
                .orElseThrow(() -> new IllegalStateException("Scheduler service is unavailable"));
        scheduler = service.openScope("g-core-events");
        bus = new DefaultEventBus(DispatchExecutors.of(async, scheduler),
                DefaultEventBus.DEFAULT_QUEUE_CAPACITY, diagnostics);
        context.register(GCoreServiceKeys.EVENTS, bus);
    }

    @Override
    public void stop() {
        if (bus != null) {
            bus.close();
            bus = null;
        }
        if (scheduler != null) {
            scheduler.close();
            scheduler = null;
        }
    }
}
