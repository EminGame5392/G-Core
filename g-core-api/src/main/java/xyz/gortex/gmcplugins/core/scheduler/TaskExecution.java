// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

/** Context captured for one task callback. */
public interface TaskExecution {
    TaskTarget target();
    boolean cancellationRequested();
}
