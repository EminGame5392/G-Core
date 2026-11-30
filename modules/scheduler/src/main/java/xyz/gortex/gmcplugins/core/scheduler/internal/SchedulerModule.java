// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.internal;

import java.util.Collections;
import java.util.Objects;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.scheduler.spi.SchedulerBackend;

/** Runtime lifecycle boundary for the scheduler service. */
public final class SchedulerModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-scheduler"), ModuleVersion.parse("1.0.0"),
            Collections.emptyList());

    private final SchedulerBackend backend;
    private final Consumer<GCoreProblem> diagnostics;
    private ModuleContext context;
    private DefaultSchedulerService service;

    public SchedulerModule(SchedulerBackend backend, Consumer<GCoreProblem> diagnostics) {
        this.backend = Objects.requireNonNull(backend, "backend");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override public ModuleDescriptor descriptor() { return DESCRIPTOR; }

    @Override
    public void initialize(ModuleContext context) {
        if (this.context != null) throw new IllegalStateException("Scheduler module is initialized");
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) {
            throw new IllegalStateException("Scheduler module cannot be started");
        }
        DefaultSchedulerService candidate = new DefaultSchedulerService(backend, diagnostics);
        context.register(GCoreServiceKeys.SCHEDULER, candidate);
        service = candidate;
    }

    @Override
    public void stop() {
        if (service != null) service.close();
        service = null;
    }
}
