// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

/**
 * Lifecycle state of the complete module runtime.
 */
public enum RuntimeState {
    /** Runtime has not been started. */
    NEW,

    /** Runtime is initializing or starting modules. */
    STARTING,

    /** All modules are healthy and running. */
    RUNNING,

    /** Required roots run while an optional branch has failed. */
    DEGRADED,

    /** Runtime shutdown is in progress. */
    STOPPING,

    /** Runtime has stopped. */
    STOPPED,

    /** Required startup or shutdown work failed. */
    FAILED
}
