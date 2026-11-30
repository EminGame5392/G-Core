// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.concurrent.RejectedExecutionException;

/** Narrow port over the single server thread of Paper 1.16.5. */
public interface MainThread {
    /** Cancels a scheduled main-thread task. */
    @FunctionalInterface
    interface Cancellation {
        void cancel();
    }

    boolean isPrimaryThread();

    /**
     * Runs the task on the server thread after the delay.
     *
     * @throws RejectedExecutionException when the server no longer accepts tasks
     */
    Cancellation runLater(Runnable task, long delayTicks);

    /**
     * Runs the task repeatedly on the server thread.
     *
     * @throws RejectedExecutionException when the server no longer accepts tasks
     */
    Cancellation runRepeating(Runnable task, long delayTicks, long periodTicks);
}
