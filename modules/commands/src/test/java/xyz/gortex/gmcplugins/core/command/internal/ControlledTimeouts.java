// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.command.internal;

import java.util.concurrent.atomic.AtomicBoolean;

final class ControlledTimeouts implements SuggestionExecutor.TimeoutScheduler {
    private Runnable pending;
    private long delayMillis;
    private AtomicBoolean cancelled;

    @Override
    public AutoCloseable schedule(Runnable action, long delayMillis) {
        this.pending = action;
        this.delayMillis = delayMillis;
        this.cancelled = new AtomicBoolean();
        return () -> cancelled.set(true);
    }

    long delayMillis() {
        return delayMillis;
    }

    void fire() {
        if (pending != null && !cancelled.get()) pending.run();
    }
}
