// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

/** Handle of an event or message subscription. Cancelling is idempotent. */
public interface Subscription extends AutoCloseable {
    boolean active();

    /** Stops delivery; queued but not yet started items are discarded. */
    void cancel();

    @Override
    default void close() {
        cancel();
    }
}
