// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.spi;

import java.util.UUID;

/** Platform view of online players; called from any thread, must not block. */
@FunctionalInterface
public interface PlayerPresence {
    /** Presence of a server without players, for example in tests. */
    PlayerPresence NONE = player -> false;

    boolean isOnline(UUID player);
}
