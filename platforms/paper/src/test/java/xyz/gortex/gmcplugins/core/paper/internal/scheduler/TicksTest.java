// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.paper.internal.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class TicksTest {
    @Test
    void delaysRoundUpToWholeTicks() {
        assertEquals(0L, Ticks.delay(Duration.ZERO));
        assertEquals(1L, Ticks.delay(Duration.ofNanos(1)));
        assertEquals(1L, Ticks.delay(Duration.ofMillis(50)));
        assertEquals(2L, Ticks.delay(Duration.ofMillis(51)));
        assertEquals(20L, Ticks.delay(Duration.ofSeconds(1)));
    }

    @Test
    void periodIsAtLeastOneTickAndHugeValuesSaturate() {
        assertEquals(1L, Ticks.period(Duration.ofMillis(1)));
        assertEquals(Ticks.MAX_TICKS, Ticks.delay(Duration.ofSeconds(Long.MAX_VALUE)));
        assertThrows(IllegalArgumentException.class, () -> Ticks.period(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> Ticks.delay(Duration.ofMillis(-1)));
    }
}
