// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.Executor;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;

/** Runtime lifecycle boundary for the command service. */
public final class CommandModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-commands"), ModuleVersion.parse("1.0.0"),
            Collections.emptyList());
    private final PermissionService permissions;
    private final LocalizationService localization;
    private final Executor executor;
    private final SuggestionExecutor.TimeoutScheduler timeouts;
    private ModuleContext context;
    private DefaultCommandService service;

    public CommandModule(PermissionService permissions, LocalizationService localization,
            Executor executor, SuggestionExecutor.TimeoutScheduler timeouts) {
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.localization = Objects.requireNonNull(localization, "localization");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.timeouts = Objects.requireNonNull(timeouts, "timeouts");
    }

    @Override public ModuleDescriptor descriptor() { return DESCRIPTOR; }

    @Override
    public void initialize(ModuleContext context) {
        if (this.context != null) throw new IllegalStateException("Command module is already initialized");
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) throw new IllegalStateException("Command module cannot be started");
        DefaultCommandService candidate =
                new DefaultCommandService(permissions, localization, executor, timeouts);
        context.register(GCoreServiceKeys.COMMANDS, candidate);
        service = candidate;
    }

    @Override public void stop() { service = null; }
}
