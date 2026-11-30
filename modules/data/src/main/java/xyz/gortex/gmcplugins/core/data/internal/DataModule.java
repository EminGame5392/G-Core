// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.util.Collections;
import java.util.Objects;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;

/** Runtime lifecycle boundary of the database service. */
public final class DataModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-data"), ModuleVersion.parse("1.0.0"),
            Collections.emptyList());

    private final DefaultDatabaseService service;
    private ModuleContext context;
    private boolean started;

    public DataModule(DefaultDatabaseService service) {
        this.service = Objects.requireNonNull(service, "service");
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void initialize(ModuleContext value) {
        if (context != null) {
            throw new IllegalStateException("Data module is initialized");
        }
        context = Objects.requireNonNull(value, "context");
    }

    @Override
    public void start() {
        if (context == null || started) {
            throw new IllegalStateException("Data module cannot be started");
        }
        context.register(GCoreServiceKeys.DATABASE, service);
        started = true;
    }

    @Override
    public void stop() {
        service.close();
    }
}
