// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;

/**
 * Publishes the Phase 2 services that the adapter assembles itself. The command service
 * needs the concrete permission and localization services, so they are created before
 * the module runtime and only their publication is owned by this module.
 */
final class CoreServicesModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-paper-services"), ModuleVersion.parse("1.0.0"),
            Collections.emptyList());

    private final ConfigurationService configurations;
    private final LocalizationService localization;
    private final PermissionService permissions;
    private final CommandService commands;
    private final List<AutoCloseable> onStop;
    private ModuleContext context;

    CoreServicesModule(ConfigurationService configurations, LocalizationService localization,
            PermissionService permissions, CommandService commands, List<AutoCloseable> onStop) {
        this.configurations = Objects.requireNonNull(configurations, "configurations");
        this.localization = Objects.requireNonNull(localization, "localization");
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.onStop = new ArrayList<AutoCloseable>(onStop);
    }

    @Override public ModuleDescriptor descriptor() { return DESCRIPTOR; }

    @Override
    public void initialize(ModuleContext value) {
        if (context != null) throw new IllegalStateException("Paper services module is initialized");
        context = Objects.requireNonNull(value, "context");
    }

    @Override
    public void start() {
        context.register(GCoreServiceKeys.CONFIGURATION, configurations);
        context.register(GCoreServiceKeys.LOCALIZATION, localization);
        context.register(GCoreServiceKeys.PERMISSIONS, permissions);
        context.register(GCoreServiceKeys.COMMANDS, commands);
    }

    /** Closes owned resources in reverse creation order. */
    @Override
    public void stop() throws Exception {
        Exception first = null;
        for (int index = onStop.size() - 1; index >= 0; index--) {
            try {
                onStop.get(index).close();
            } catch (Exception failure) {
                if (first == null) first = failure; else first.addSuppressed(failure);
            }
        }
        if (first != null) throw first;
    }
}
