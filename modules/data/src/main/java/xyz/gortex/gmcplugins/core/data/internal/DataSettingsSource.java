// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/** Supplies the operator database settings once the platform has loaded them. */
@FunctionalInterface
public interface DataSettingsSource {
    CompletionStage<DataSettings> settings();

    static DataSettingsSource fixed(DataSettings settings) {
        Objects.requireNonNull(settings, "settings");
        return () -> CompletableFuture.completedFuture(settings);
    }
}
