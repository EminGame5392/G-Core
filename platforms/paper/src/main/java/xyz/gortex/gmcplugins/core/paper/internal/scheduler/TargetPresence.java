// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.UUID;

/** Checks whether a region or entity target can still accept work. */
public interface TargetPresence {
    boolean worldLoaded(UUID worldId);

    boolean entityPresent(UUID entityId);
}
