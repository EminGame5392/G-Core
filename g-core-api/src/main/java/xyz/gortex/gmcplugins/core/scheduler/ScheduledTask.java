// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

/** Callback executed by the dispatcher owning its target. */
@FunctionalInterface
public interface ScheduledTask {
    void run(TaskExecution execution) throws Exception;
}
