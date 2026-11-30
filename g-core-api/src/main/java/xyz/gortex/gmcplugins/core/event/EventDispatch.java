// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

/**
 * Thread on which a subscriber receives events or messages. Handlers are never invoked on the
 * publishing thread; each subscription receives its events in publication order.
 */
public enum EventDispatch {
    /** Bounded G-Core worker pool. Must not touch world state. */
    ASYNC,
    /** Server global (main) thread through the scheduler. */
    GLOBAL
}
