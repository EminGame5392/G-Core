// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.command;

import xyz.gortex.gmcplugins.core.command.CommandDefinition;

/** Installs an accepted G-Core command into the platform command map. */
public interface CommandRegistrar {
    /**
     * Makes the command visible to the platform.
     *
     * @return handle that removes exactly this platform command
     */
    AutoCloseable install(CommandDefinition definition);
}
