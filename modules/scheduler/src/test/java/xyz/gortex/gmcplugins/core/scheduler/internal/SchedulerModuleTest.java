// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.scheduler.spi.BackendScheduleResult;

class SchedulerModuleTest {
    @Test
    void lifecyclePublishesAndRemovesSchedulerService() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        SchedulerModule module = new SchedulerModule(
                (request, task) -> BackendScheduleResult.accepted(() -> true),
                problem -> { });
        ModuleRuntime runtime = new ModuleRuntime(Collections.singletonList(module), services);

        runtime.start();
        assertTrue(services.find(GCoreServiceKeys.SCHEDULER).isPresent());

        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.SCHEDULER).isPresent());
    }
}
