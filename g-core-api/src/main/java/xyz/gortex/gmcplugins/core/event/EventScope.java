// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

/** Subscriptions owned by one plugin; closing the scope cancels all of them. */
public interface EventScope extends AutoCloseable {
    String ownerId();

    <E> Subscription subscribe(EventType<E> type, EventDispatch dispatch, EventHandler<E> handler);

    boolean closed();

    @Override
    void close();
}
