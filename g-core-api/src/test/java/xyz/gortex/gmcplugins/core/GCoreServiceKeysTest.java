// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.permission.PermissionService;

class GCoreServiceKeysTest {
    @Test
    void phaseTwoKeysUseCoreNamespace() {
        assertEquals("g-core", GCoreServiceKeys.CONFIGURATION.namespace());
        assertEquals("configuration", GCoreServiceKeys.CONFIGURATION.name());
        assertEquals(ConfigurationService.class, GCoreServiceKeys.CONFIGURATION.type());
        assertEquals(LocalizationService.class, GCoreServiceKeys.LOCALIZATION.type());
        assertEquals(CommandService.class, GCoreServiceKeys.COMMANDS.type());
        assertEquals(PermissionService.class, GCoreServiceKeys.PERMISSIONS.type());
    }
}
