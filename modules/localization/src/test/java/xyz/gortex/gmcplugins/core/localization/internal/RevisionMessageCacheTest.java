// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.localization.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class RevisionMessageCacheTest {
    @Test
    void reportsEachMissingKeyOncePerRevision() {
        AtomicInteger reports = new AtomicInteger();
        RevisionMessageCache cache = new RevisionMessageCache(value -> reports.incrementAndGet());

        cache.missing(1L, "g-test:missing");
        cache.missing(1L, "g-test:missing");
        cache.missing(2L, "g-test:missing");

        assertEquals(2, reports.get());
    }
}
