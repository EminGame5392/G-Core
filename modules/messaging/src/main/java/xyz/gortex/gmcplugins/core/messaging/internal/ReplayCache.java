// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.messaging.internal;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Remembers message ids for twice the clock window. When full it rejects new ids instead of
 * evicting live ones: an attacker must not be able to flush the cache and replay.
 */
final class ReplayCache {
    /** Default capacity. */
    static final int DEFAULT_CAPACITY = 100_000;

    enum Result { ACCEPTED, DUPLICATE, FULL }

    private final int capacity;
    private final long retentionMillis;
    private final LongSupplier clock;
    private final LinkedHashMap<UUID, Long> expiries = new LinkedHashMap<UUID, Long>();

    ReplayCache(int capacity, long retentionMillis, LongSupplier clock) {
        if (capacity < 1 || retentionMillis < 1) {
            throw new IllegalArgumentException("capacity and retention must be positive");
        }
        this.capacity = capacity;
        this.retentionMillis = retentionMillis;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    synchronized Result add(UUID id) {
        long now = clock.getAsLong();
        Iterator<Map.Entry<UUID, Long>> oldest = expiries.entrySet().iterator();
        while (oldest.hasNext()) {
            if (oldest.next().getValue() > now) {
                break;
            }
            oldest.remove();
        }
        if (expiries.containsKey(id)) {
            return Result.DUPLICATE;
        }
        if (expiries.size() >= capacity) {
            return Result.FULL;
        }
        expiries.put(id, now + retentionMillis);
        return Result.ACCEPTED;
    }

    synchronized int size() {
        return expiries.size();
    }
}
