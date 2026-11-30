// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

import java.time.Duration;

/** Scheduler operations bound to one ownership target. */
public interface TaskDispatcher {
    TaskTarget target();
    TaskHandle execute(ScheduledTask task);
    TaskHandle schedule(Duration delay, ScheduledTask task);
    TaskHandle repeat(Duration initialDelay, Duration interval, ScheduledTask task);
}
