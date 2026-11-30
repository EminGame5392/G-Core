// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import java.nio.file.Path;
import java.util.concurrent.CompletionStage;
import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Lifecycle handle for a registered configuration. */
public interface ConfigurationRegistration<T> extends AutoCloseable {
    ConfigurationSnapshot<T> snapshot();

    CompletionStage<GCoreResult<Path>> writeMigrated();

    @Override
    void close();
}
