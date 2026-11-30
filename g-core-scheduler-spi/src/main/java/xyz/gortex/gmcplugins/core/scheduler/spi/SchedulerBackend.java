// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler.spi;

/** Platform boundary responsible only for routing and cancellation. */
public interface SchedulerBackend {
    BackendScheduleResult schedule(SchedulerRequest request, Runnable task);
}
