// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.config;

/** Controls how a schema handles keys it does not define. */
public enum UnknownKeyPolicy {
    REJECT,
    WARN,
    IGNORE
}
