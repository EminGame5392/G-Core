// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

/** Creates isolated scheduler lifetimes for plugin consumers. */
public interface SchedulerService {
    SchedulerScope openScope(String ownerId);
}
