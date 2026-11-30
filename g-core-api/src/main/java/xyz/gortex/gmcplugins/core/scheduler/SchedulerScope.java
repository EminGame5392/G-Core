// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

/** Plugin-owned task lifetime. */
public interface SchedulerScope extends AutoCloseable {
    String ownerId();
    TaskDispatcher global();
    TaskDispatcher region(RegionTarget target);
    TaskDispatcher entity(EntityTarget target);
    TaskDispatcher async();
    boolean closed();
    @Override void close();
}
