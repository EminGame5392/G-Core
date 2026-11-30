// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Performs one deterministic, I/O-free configuration migration. */
public interface MigrationStep {
    int fromVersion();

    int toVersion();

    GCoreResult<ConfigNode> migrate(ConfigNode source);
}
