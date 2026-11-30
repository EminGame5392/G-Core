// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.gui.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.gui.GuiScope;
import xyz.gortex.gmcplugins.core.runtime.module.GCoreModule;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleContext;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleDescriptor;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleId;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleVersion;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;

class GuiModuleTest {
    @Test
    void lifecyclePublishesGuiAfterSchedulerAndClosesScopes() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        GuiTestHarness.FakeSchedulerService scheduler =
                new GuiTestHarness.FakeSchedulerService();
        GuiModule gui = new GuiModule(
                new GuiTestHarness.FakeGuiBackend(), Runnable::run, problem -> { });
        ModuleRuntime runtime = new ModuleRuntime(
                Arrays.asList(new SchedulerStubModule(scheduler), gui), services);

        runtime.start();
        assertTrue(services.find(GCoreServiceKeys.GUI).isPresent());
        GuiScope scope = services.find(GCoreServiceKeys.GUI).get().openScope("g-test");

        runtime.close();

        assertTrue(scope.closed());
        assertFalse(services.find(GCoreServiceKeys.GUI).isPresent());
        assertFalse(services.find(GCoreServiceKeys.SCHEDULER).isPresent());
    }

    private static final class SchedulerStubModule implements GCoreModule {
        private final SchedulerService scheduler;
        private ModuleContext context;

        private SchedulerStubModule(SchedulerService scheduler) {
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
        }
    }
}
