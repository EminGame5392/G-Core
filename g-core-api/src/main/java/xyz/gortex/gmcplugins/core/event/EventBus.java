// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

/**
 * Local typed event bus of one server. Events are immutable notifications: no cancellation,
 * no priorities, no synchronous delivery.
 */
public interface EventBus {
    /**
     * Opens a scope for the owner's subscriptions.
     *
     * @param ownerId plugin id, pattern {@code [a-z0-9][a-z0-9._-]{0,63}}
     * @return new scope
     */
    EventScope openScope(String ownerId);

    /**
     * Enqueues the event for every active subscription of the type. Never blocks and never
     * runs handlers on the calling thread.
     *
     * @param type event type
     * @param event immutable event
     * @param <E> event class
     * @return how many subscriptions accepted or dropped the event
     */
    <E> EventDelivery publish(EventType<E> type, E event);
}
