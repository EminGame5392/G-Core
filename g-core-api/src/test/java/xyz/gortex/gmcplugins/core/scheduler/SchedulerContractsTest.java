// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class SchedulerContractsTest {
    @Test
    void taskTargetsRetainOwnershipIdentity() {
        UUID world = UUID.randomUUID();
        UUID entity = UUID.randomUUID();
        RegionTarget region = RegionTarget.of(world, 32, -16);

        assertEquals(world, region.worldId());
        assertEquals(32, region.blockX());
        assertEquals(-16, region.blockZ());
        assertEquals(TaskTarget.Type.REGION, TaskTarget.region(region).type());
        assertEquals(region, TaskTarget.region(region).region().get());
        assertEquals(entity, TaskTarget.entity(EntityTarget.of(entity)).entity().get().entityId());
        assertEquals(TaskTarget.Type.GLOBAL, TaskTarget.global().type());
        assertEquals(TaskTarget.Type.ASYNC, TaskTarget.async().type());
        assertFalse(TaskTarget.global().region().isPresent());
        assertEquals(TaskTarget.global(), TaskTarget.global());
        assertEquals(TaskTarget.region(region).hashCode(), TaskTarget.region(region).hashCode());
        assertNotEquals(TaskTarget.global(), TaskTarget.async());
        assertNotEquals(region, RegionTarget.of(world, 33, -16));
        assertEquals(EntityTarget.of(entity), EntityTarget.of(entity));
        assertEquals(EntityTarget.of(entity).hashCode(), EntityTarget.of(entity).hashCode());
        assertEquals(6, TaskStatus.values().length);
    }

    @Test
    void targetsRejectMissingOwnershipIdentity() {
        assertThrows(NullPointerException.class, () -> RegionTarget.of(null, 0, 0));
        assertThrows(NullPointerException.class, () -> EntityTarget.of(null));
        assertThrows(NullPointerException.class, () -> TaskTarget.region(null));
        assertThrows(NullPointerException.class, () -> TaskTarget.entity(null));
    }
}
