// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core;

import xyz.gortex.gmcplugins.core.command.CommandService;
import xyz.gortex.gmcplugins.core.config.ConfigurationService;
import xyz.gortex.gmcplugins.core.data.DatabaseService;
import xyz.gortex.gmcplugins.core.event.EventBus;
import xyz.gortex.gmcplugins.core.gui.GuiService;
import xyz.gortex.gmcplugins.core.localization.LocalizationService;
import xyz.gortex.gmcplugins.core.messaging.MessagingService;
import xyz.gortex.gmcplugins.core.permission.PermissionService;
import xyz.gortex.gmcplugins.core.scheduler.SchedulerService;
import xyz.gortex.gmcplugins.core.service.ServiceKey;

/** Stable keys for services implemented by G-Core. */
public final class GCoreServiceKeys {
    public static final ServiceKey<ConfigurationService> CONFIGURATION =
            ServiceKey.of("g-core", "configuration", ConfigurationService.class);
    public static final ServiceKey<LocalizationService> LOCALIZATION =
            ServiceKey.of("g-core", "localization", LocalizationService.class);
    public static final ServiceKey<CommandService> COMMANDS =
            ServiceKey.of("g-core", "commands", CommandService.class);
    public static final ServiceKey<PermissionService> PERMISSIONS =
            ServiceKey.of("g-core", "permissions", PermissionService.class);
    public static final ServiceKey<SchedulerService> SCHEDULER =
            ServiceKey.of("g-core", "scheduler", SchedulerService.class);
    public static final ServiceKey<DatabaseService> DATABASE =
            ServiceKey.of("g-core", "database", DatabaseService.class);
    public static final ServiceKey<GuiService> GUI =
            ServiceKey.of("g-core", "gui", GuiService.class);
    public static final ServiceKey<EventBus> EVENTS =
            ServiceKey.of("g-core", "events", EventBus.class);
    public static final ServiceKey<MessagingService> MESSAGING =
            ServiceKey.of("g-core", "messaging", MessagingService.class);

    private GCoreServiceKeys() {
        throw new AssertionError("No instances");
    }
}
