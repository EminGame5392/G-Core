// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.util.Collections;
import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.event.internal.DispatchExecutors;
import xyz.gortex.gmcplugins.core.messaging.spi.PlayerPresence;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDependency;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerScope;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

/**
 * Publishes {@link GCoreServiceKeys#MESSAGING}. The service is registered immediately and
 * activated when the settings stage completes; until then network operations fail with
 * {@code MSG_UNAVAILABLE}.
 */
public final class MessagingModule implements GCoreModule {
    private static final ModuleDescriptor DESCRIPTOR = ModuleDescriptor.of(
            ModuleId.of("g-core-messaging"), ModuleVersion.parse("1.0.0"),
            Collections.singletonList(ModuleDependency.required(
                    ModuleId.of("g-core-scheduler"),
                    ModuleVersion.parse("1.0.0"),
                    ModuleVersion.parse("2.0.0"))));

    private final Supplier<CompletionStage<MessagingSettings>> settings;
    private final Executor async;
    private final PlayerPresence presence;
    private final TransportFactory transports;
    private final SecretLookup secrets;
    private final Consumer<GCoreProblem> diagnostics;
    private ModuleContext context;
    private SchedulerScope scheduler;
    private DefaultMessagingService service;

    public MessagingModule(Supplier<CompletionStage<MessagingSettings>> settings, Executor async,
            PlayerPresence presence, TransportFactory transports, SecretLookup secrets,
            Consumer<GCoreProblem> diagnostics) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.async = Objects.requireNonNull(async, "async");
        this.presence = Objects.requireNonNull(presence, "presence");
        this.transports = Objects.requireNonNull(transports, "transports");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void initialize(ModuleContext value) {
        if (context != null) {
            throw new IllegalStateException("Messaging module is initialized");
        }
        context = Objects.requireNonNull(value, "context");
    }

    @Override
    public void start() {
        if (context == null || service != null) {
            throw new IllegalStateException("Messaging module cannot be started");
        }
        SchedulerService schedulers = context.services().find(GCoreServiceKeys.SCHEDULER)
                .orElseThrow(() -> new IllegalStateException("Scheduler service is unavailable"));
        scheduler = schedulers.openScope("g-core-messaging");
        DefaultMessagingService candidate = new DefaultMessagingService(
                DispatchExecutors.of(async, scheduler), async, presence, transports, secrets, diagnostics);
        context.register(GCoreServiceKeys.MESSAGING, candidate);
        service = candidate;
        settings.get().whenComplete((value, failure) -> {
            if (failure != null || value == null) {
                diagnostics.accept(GCoreProblem.of(DefaultMessagingService.CONFIG_INVALID,
                        "gcore.error.messaging.diagnostic")
                        .withContext(Collections.singletonMap("reason", "settings")));
            } else {
                candidate.activate(value);
            }
        });
    }

    @Override
    public void stop() {
        if (service != null) {
            service.close();
            service = null;
        }
        if (scheduler != null) {
            scheduler.close();
            scheduler = null;
        }
    }
}
