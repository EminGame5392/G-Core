// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data;

/** Coarse availability of a database profile. */
public enum DatabaseStatus {
    /** No recent connection failures. */
    UP,
    /** Connection failures happened, but operations are still attempted. */
    DEGRADED,
    /** The circuit breaker rejects operations until a probe succeeds. */
    DOWN
}
