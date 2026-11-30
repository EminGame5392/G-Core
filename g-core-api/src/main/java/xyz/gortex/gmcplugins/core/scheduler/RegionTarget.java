// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

import java.util.Objects;
import java.util.UUID;

/** Immutable world position used to select a region owner. */
public final class RegionTarget {
    private final UUID worldId;
    private final int blockX;
    private final int blockZ;

    private RegionTarget(UUID worldId, int blockX, int blockZ) {
        this.worldId = Objects.requireNonNull(worldId, "worldId");
        this.blockX = blockX;
        this.blockZ = blockZ;
    }

    public static RegionTarget of(UUID worldId, int blockX, int blockZ) {
        return new RegionTarget(worldId, blockX, blockZ);
    }

    public UUID worldId() { return worldId; }
    public int blockX() { return blockX; }
    public int blockZ() { return blockZ; }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof RegionTarget)) return false;
        RegionTarget that = (RegionTarget) other;
        return blockX == that.blockX && blockZ == that.blockZ && worldId.equals(that.worldId);
    }

    @Override
    public int hashCode() { return Objects.hash(worldId, blockX, blockZ); }
}
