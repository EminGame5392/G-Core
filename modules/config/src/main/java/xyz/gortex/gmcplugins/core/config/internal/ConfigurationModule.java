// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.Executor;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;

/** Runtime lifecycle boundary for the configuration service. */
public final class ConfigurationModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-config"),
            ModuleVersion.parse("1.0.0"),
            Collections.emptyList());

    private final Path rootDirectory;
    private final Executor executor;
    private final ReloadCoordinator coordinator;
    private ModuleContext context;
    private DefaultConfigurationService service;

    public ConfigurationModule(
            Path rootDirectory, Executor executor, ReloadCoordinator coordinator) {
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void initialize(ModuleContext context) {
        if (this.context != null) {
            throw new IllegalStateException("Configuration module is already initialized");
        }
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) {
            throw new IllegalStateException("Configuration module cannot be started");
        }
        DefaultConfigurationService candidate =
                new DefaultConfigurationService(rootDirectory, executor, coordinator);
        try {
            context.register(GCoreServiceKeys.CONFIGURATION, candidate);
            service = candidate;
        } catch (RuntimeException error) {
            candidate.close();
            throw error;
        }
    }

    @Override
    public void stop() {
        if (service != null) {
            service.close();
            service = null;
        }
    }
}
