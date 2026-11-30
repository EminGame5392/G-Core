// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.util.concurrent.CompletionStage;

/** Registers typed configurations and coordinates their reload. */
public interface ConfigurationService {
    <T> ConfigurationRegistration<T> register(ConfigurationDefinition<T> definition);

    CompletionStage<ReloadResult> reloadAll();
}
