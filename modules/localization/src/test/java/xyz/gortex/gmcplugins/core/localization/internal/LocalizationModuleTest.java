// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.GCoreServiceKeys;
import xyz.gortex.gmcplugins.core.runtime.module.ModuleRuntime;
import xyz.gortex.gmcplugins.core.runtime.reload.ReloadCoordinator;
import xyz.gortex.gmcplugins.core.runtime.reload.RuntimeRevision;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;
import xyz.gortex.gmcplugins.core.text.TextServiceKeys;

class LocalizationModuleTest {
    @Test
    void lifecyclePublishesBothLocalizationViews() {
        MutableServiceRegistry services = new MutableServiceRegistry();
        LocalizationModule module = new LocalizationModule(
                Runnable::run,
                new ReloadCoordinator(RuntimeRevision.empty()),
                Collections::emptyMap,
                value -> { });
        ModuleRuntime runtime = new ModuleRuntime(Collections.singletonList(module), services);

        runtime.start();
        assertTrue(services.find(GCoreServiceKeys.LOCALIZATION).isPresent());
        assertTrue(services.find(TextServiceKeys.LOCALIZATION).isPresent());

        runtime.close();
        assertFalse(services.find(GCoreServiceKeys.LOCALIZATION).isPresent());
        assertFalse(services.find(TextServiceKeys.LOCALIZATION).isPresent());
    }
}
