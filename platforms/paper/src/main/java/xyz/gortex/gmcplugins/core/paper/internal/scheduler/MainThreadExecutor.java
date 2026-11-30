// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import java.util.Objects;
import java.util.concurrent.Executor;

/** Runs inline on the server thread, otherwise queues the task for the next tick. */
public final class MainThreadExecutor implements Executor {
    private final MainThread mainThread;

    public MainThreadExecutor(MainThread mainThread) {
        this.mainThread = Objects.requireNonNull(mainThread, "mainThread");
    }

    @Override
    public void execute(Runnable command) {
        Objects.requireNonNull(command, "command");
        if (mainThread.isPrimaryThread()) {
            command.run();
        } else {
            mainThread.runLater(command, 0L);
        }
    }
}
