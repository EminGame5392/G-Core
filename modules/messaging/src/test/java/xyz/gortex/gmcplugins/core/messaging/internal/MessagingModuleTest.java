// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.messaging.MessagingService;
import xyz.gortex.gmcplugins.core.messaging.MessagingStatus;
import xyz.gortex.gmcplugins.core.messaging.spi.PlayerPresence;
import xyz.gortex.gmcplugins.core.result.GCoreProblem;
import xyz.gortex.gmcplugins.core.result.GCoreResult;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.scheduler.internal.SchedulerModule;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;

class MessagingModuleTest {
    private static final SecretLookup NO_SECRETS =
            reference -> GCoreResult.failure(GCoreProblem.of("CONFIG_SECRET_MISSING", "x"));

    @Test
    void registersTheServiceAndActivatesItWhenSettingsArrive() {
        CompletableFuture<MessagingSettings> settings = new CompletableFuture<MessagingSettings>();
        MutableServiceRegistry services = new MutableServiceRegistry();
        MessagingModule module = new MessagingModule(() -> settings, Runnable::run, PlayerPresence.NONE,
                TransportFactory.NONE, NO_SECRETS, problem -> { });
        ModuleRuntime runtime = runtime(module, services);
        runtime.start();
        MessagingService service = services.find(GCoreServiceKeys.MESSAGING).get();
        assertEquals(MessagingStatus.DOWN, service.status());
        settings.complete(MessagingSettings.defaults());
        assertEquals(MessagingStatus.LOCAL_ONLY, service.status());
        assertThrows(IllegalStateException.class, module::start);
        assertThrows(IllegalStateException.class, () -> module.initialize(null));
        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.MESSAGING).isPresent());
        assertEquals(MessagingStatus.DOWN, service.status());
        assertEquals("g-core-messaging", module.descriptor().id().value());
    }

    @Test
    void failedSettingsAreReportedAndLeaveTheServiceDown() {
        List<GCoreProblem> problems = new CopyOnWriteArrayList<GCoreProblem>();
        CompletableFuture<MessagingSettings> failed = new CompletableFuture<MessagingSettings>();
        failed.completeExceptionally(new IllegalStateException("io"));
        MutableServiceRegistry services = new MutableServiceRegistry();
        ModuleRuntime runtime = runtime(new MessagingModule(() -> failed, Runnable::run, PlayerPresence.NONE,
                TransportFactory.NONE, NO_SECRETS, problems::add), services);
        runtime.start();
        assertEquals(MessagingStatus.DOWN, services.find(GCoreServiceKeys.MESSAGING).get().status());
        assertEquals("settings", problems.get(0).context().get("reason"));
        runtime.close();

        MessagingModule unstarted = new MessagingModule(() -> failed, Runnable::run, PlayerPresence.NONE,
                TransportFactory.NONE, NO_SECRETS, problem -> { });
        assertThrows(IllegalStateException.class, unstarted::start);
        unstarted.stop();
    }

    private static ModuleRuntime runtime(MessagingModule module, MutableServiceRegistry services) {
        return new ModuleRuntime(Arrays.asList(new SchedulerModule(
                (request, task) -> BackendScheduleResult.accepted(() -> true), problem -> { }), module), services);
    }
}
