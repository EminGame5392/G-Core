// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging;

/** State of the network transport. */
public enum MessagingStatus {
    /** Connected. */
    UP,
    /** Connected, but frames were recently dropped or the connection was restored. */
    DEGRADED,
    /** Not connected or not configured yet; network sends fail with {@code MSG_UNAVAILABLE}. */
    DOWN,
    /** No network transport: the server is a network of one node. */
    LOCAL_ONLY
}
