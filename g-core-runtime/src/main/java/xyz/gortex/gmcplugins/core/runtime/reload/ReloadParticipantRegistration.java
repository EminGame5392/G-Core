// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.reload;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** Idempotent lifecycle handle for a reload participant. */
public final class ReloadParticipantRegistration implements AutoCloseable {
    private final String id;
    private final Runnable closeAction;
    private final AtomicBoolean closed = new AtomicBoolean();

    ReloadParticipantRegistration(String id, Runnable closeAction) {
        this.id = Objects.requireNonNull(id, "id");
        this.closeAction = Objects.requireNonNull(closeAction, "closeAction");
    }

    public String id() {
        return id;
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            closeAction.run();
        }
    }
}
