// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;

class ConfigurationModuleTest {
    @TempDir Path root;

    @Test
    void lifecyclePublishesAndRemovesConfigurationService() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        ConfigurationModule module = new ConfigurationModule(
                root,
                Runnable::run,
                new ReloadCoordinator(RuntimeRevision.empty()));
        ModuleRuntime runtime = new ModuleRuntime(Collections.singletonList(module), services);

        runtime.start();
        assertTrue(services.find(GCoreServiceKeys.CONFIGURATION).isPresent());

        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.CONFIGURATION).isPresent());
    }
}
