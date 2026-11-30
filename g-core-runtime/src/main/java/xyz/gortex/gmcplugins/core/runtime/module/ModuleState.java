// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

/**
 * Observable lifecycle state of a module.
 */
public enum ModuleState {
    /** Module has not started initialization. */
    NEW,

    /** Module is being initialized or started. */
    STARTING,

    /** Module is healthy and running. */
    RUNNING,

    /** Module is running with reduced capabilities. */
    DEGRADED,

    /** Module shutdown is in progress. */
    STOPPING,

    /** Module has stopped. */
    STOPPED,

    /** Module initialization, startup, or shutdown failed. */
    FAILED
}
