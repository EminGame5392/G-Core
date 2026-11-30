// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

import java.util.Objects;
import java.util.UUID;

/** Immutable entity identity used to select an entity owner. */
public final class EntityTarget {
    private final UUID entityId;

    private EntityTarget(UUID entityId) {
        this.entityId = Objects.requireNonNull(entityId, "entityId");
    }

    public static EntityTarget of(UUID entityId) { return new EntityTarget(entityId); }
    public UUID entityId() { return entityId; }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof EntityTarget
                && entityId.equals(((EntityTarget) other).entityId);
    }

    @Override
    public int hashCode() { return entityId.hashCode(); }
}
