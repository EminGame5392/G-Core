// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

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

/** Runtime lifecycle boundary for the permission service. */
public final class PermissionModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-permissions"),
            ModuleVersion.parse("1.0.0"),
            Collections.emptyList());

    private final Consumer<GCoreProblem> diagnostics;
    private ModuleContext context;
    private DefaultPermissionService service;

    public PermissionModule(Consumer<GCoreProblem> diagnostics) {
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void initialize(ModuleContext context) {
        if (this.context != null) {
            throw new IllegalStateException("Permission module is already initialized");
        }
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) {
            throw new IllegalStateException("Permission module cannot be started");
        }
        DefaultPermissionService candidate = new DefaultPermissionService(diagnostics);
        context.register(GCoreServiceKeys.PERMISSIONS, candidate);
        service = candidate;
    }

    @Override
    public void stop() {
        service = null;
    }
}
