// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.gui.spi.GuiBackend;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDependency;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

/** Runtime lifecycle boundary for the GUI service. */
public final class GuiModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-gui"),
            ModuleVersion.parse("1.0.0"),
            Collections.singletonList(ModuleDependency.required(
                    ModuleId.of("g-core-scheduler"),
                    ModuleVersion.parse("1.0.0"),
                    ModuleVersion.parse("2.0.0"))));

    private final GuiBackend backend;
    private final Executor actionExecutor;
    private final Consumer<GCoreProblem> diagnostics;
    private ModuleContext context;
    private DefaultGuiService service;

    public GuiModule(
            GuiBackend backend,
            Executor actionExecutor,
            Consumer<GCoreProblem> diagnostics) {
        this.backend = Objects.requireNonNull(backend, "backend");
        this.actionExecutor = Objects.requireNonNull(actionExecutor, "actionExecutor");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override public ModuleDescriptor descriptor() { return DESCRIPTOR; }

    @Override
    public void initialize(ModuleContext context) {
        if (this.context != null) throw new IllegalStateException("GUI module is initialized");
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) {
            throw new IllegalStateException("GUI module cannot be started");
        }
        SchedulerService scheduler = context.services().find(GCoreServiceKeys.SCHEDULER)
                .orElseThrow(() -> new IllegalStateException("Scheduler service is unavailable"));
        DefaultGuiService candidate =
                new DefaultGuiService(scheduler, backend, actionExecutor, diagnostics);
        context.register(GCoreServiceKeys.GUI, candidate);
        service = candidate;
    }

    @Override
    public void stop() {
        if (service != null) service.close();
        service = null;
    }
}
