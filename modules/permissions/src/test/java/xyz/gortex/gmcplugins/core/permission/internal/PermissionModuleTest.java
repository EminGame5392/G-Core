// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.permission.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;

class PermissionModuleTest {
    @Test
    void lifecyclePublishesPermissionService() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        ModuleRuntime runtime = new ModuleRuntime(
                Collections.singletonList(new PermissionModule(problem -> { })), services);

        runtime.start();
        assertTrue(services.find(GCoreServiceKeys.PERMISSIONS).isPresent());

        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.PERMISSIONS).isPresent());
    }
}
