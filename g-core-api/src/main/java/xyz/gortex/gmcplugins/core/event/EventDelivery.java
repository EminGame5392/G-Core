// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.event;

/** Result of {@link EventBus#publish}: queued and dropped subscription counts. */
public final class EventDelivery {
    private final int accepted;
    private final int dropped;

    private EventDelivery(int accepted, int dropped) {
        if (accepted < 0 || dropped < 0) {
            throw new IllegalArgumentException("counters must not be negative");
        }
        this.accepted = accepted;
        this.dropped = dropped;
    }

    public static EventDelivery of(int accepted, int dropped) {
        return new EventDelivery(accepted, dropped);
    }

    /** @return subscriptions that queued the event */
    public int accepted() {
        return accepted;
    }

    /** @return subscriptions whose queue was full */
    public int dropped() {
        return dropped;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof EventDelivery && ((EventDelivery) other).accepted == accepted
                && ((EventDelivery) other).dropped == dropped;
    }

    @Override
    public int hashCode() {
        return 31 * accepted + dropped;
    }

    @Override
    public String toString() {
        return "EventDelivery{accepted=" + accepted + ", dropped=" + dropped + '}';
    }
}
