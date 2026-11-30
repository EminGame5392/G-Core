// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.gui.GuiResult;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.gui.GuiSession;
import xyz.gortex.gmcplugins.core.gui.GuiSubject;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;

class GuiShutdownTest {
    private final GuiTestHarness.FakeSchedulerService scheduler =
            new GuiTestHarness.FakeSchedulerService();
    private final GuiTestHarness.FakeGuiBackend backend = new GuiTestHarness.FakeGuiBackend();
    private final MutableServiceRegistry services = new MutableServiceRegistry();
    private final ModuleRuntime runtime = new ModuleRuntime(
            Arrays.<GCoreModule>asList(
                    new CancellingSchedulerModule(scheduler),
                    new GuiModule(backend, Runnable::run, problem -> { })),
            services);
    private final GuiSubject player = GuiSubject.of(UUID.randomUUID(), "gortex");

    @Test
    void shutdownWithOpenSessionFinishesSessionWithoutDrainingQueue() {
        runtime.start();
        AtomicInteger closeEvents = new AtomicInteger();
        GuiScope scope = services.find(GCoreServiceKeys.GUI).get().openScope("g-test");
        CompletableFuture<GuiResult> opening = scope.open(player, GuiTestHarness.screen(
                "main", null, null, event -> closeEvents.incrementAndGet()))
                .toCompletableFuture();
        scheduler.runAll();
        GuiSession session = opening.join().session().get();
        CompletableFuture<GuiResult> update = session.update(
                session.revision(), GuiTestHarness.screen("next")).toCompletableFuture();

        runtime.close();

        assertFalse(session.open());
        assertEquals(1, closeEvents.get());
        assertTrue(update.isDone());
        assertEquals(GuiResult.Status.REJECTED, update.join().status());
        assertTrue(backend.session(0).closeCount() <= 1);
        assertEquals(0, scheduler.pendingTasks());
    }

    @Test
    void shutdownBetweenAcceptedOpenAndBackendCallCompletesFuture() {
        runtime.start();
        GuiScope scope = services.find(GCoreServiceKeys.GUI).get().openScope("g-test");
        CompletableFuture<GuiResult> opening = scope.open(
                player, GuiTestHarness.screen("main")).toCompletableFuture();
        assertFalse(opening.isDone());

        runtime.close();

        assertTrue(opening.isDone());
        assertEquals(GuiResult.Status.REJECTED, opening.join().status());
        assertEquals("GUI_SCOPE_CLOSED", opening.join().problem().get().code());
        scheduler.runAll();
        assertEquals(0, scheduler.pendingTasks());
    }

    @Test
    void closedScopeWithQueuedCloseStillFinishesOnShutdown() {
        runtime.start();
        AtomicInteger closeEvents = new AtomicInteger();
        GuiScope scope = services.find(GCoreServiceKeys.GUI).get().openScope("g-test");
        CompletableFuture<GuiResult> opening = scope.open(player, GuiTestHarness.screen(
                "main", null, null, event -> closeEvents.incrementAndGet()))
                .toCompletableFuture();
        scheduler.runAll();
        GuiSession session = opening.join().session().get();
        CompletableFuture<GuiResult> pluginClose = session.close().toCompletableFuture();
        scope.close();

        runtime.close();

        assertFalse(session.open());
        assertTrue(pluginClose.isDone());
        assertEquals(1, closeEvents.get());
    }

    private static final class CancellingSchedulerModule implements GCoreModule {
        private final GuiTestHarness.FakeSchedulerService scheduler;
        private ModuleContext context;

        private CancellingSchedulerModule(GuiTestHarness.FakeSchedulerService scheduler) {
            this.scheduler = scheduler;
        }

        @Override public ModuleDescriptor descriptor() {
            return ModuleDescriptor.of(
                    ModuleId.of("g-core-scheduler"),
                    ModuleVersion.parse("1.0.0"),
                    Collections.emptyList());
        }
        @Override public void initialize(ModuleContext context) { this.context = context; }
        @Override public void start() {
            context.register(GCoreServiceKeys.SCHEDULER, scheduler);
        }
        @Override public void stop() {
            scheduler.closeAll();
        }
    }
}
