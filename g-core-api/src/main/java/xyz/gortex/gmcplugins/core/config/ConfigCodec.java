// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

import xyz.gortex.gmcplugins.core.result.GCoreResult;

/** Converts between a safe configuration tree and a typed value. */
public interface ConfigCodec<T> {
    GCoreResult<T> decode(ConfigNode node);

    ConfigNode encode(T value);
}
