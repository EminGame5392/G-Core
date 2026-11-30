// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.text.TextServiceKeys;

/** Runtime lifecycle boundary for neutral and Adventure localization services. */
public final class LocalizationModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-localization"),
            ModuleVersion.parse("1.0.0"),
            Collections.emptyList());

    private final Executor executor;
    private final ReloadCoordinator coordinator;
    private final LocalePackRepository repository;
    private final Consumer<String> diagnostics;
    private ModuleContext context;
    private DefaultLocalizationService service;

    public LocalizationModule(
            Executor executor,
            ReloadCoordinator coordinator,
            LocalePackRepository repository,
            Consumer<String> diagnostics) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.repository = Objects.requireNonNull(repository, "repository");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void initialize(ModuleContext context) {
        if (this.context != null) {
            throw new IllegalStateException("Localization module is already initialized");
        }
        this.context = Objects.requireNonNull(context, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) {
            throw new IllegalStateException("Localization module cannot be started");
        }
        DefaultLocalizationService candidate = new DefaultLocalizationService(
                executor, coordinator, repository, diagnostics);
        try {
            context.register(GCoreServiceKeys.LOCALIZATION, candidate);
            context.register(TextServiceKeys.LOCALIZATION, candidate);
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
