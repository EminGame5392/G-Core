// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.scheduler;

import java.util.Objects;
import java.util.Optional;

/** Typed scheduler ownership target. */
public final class TaskTarget {
    public enum Type { GLOBAL, REGION, ENTITY, ASYNC }

    private static final TaskTarget GLOBAL = new TaskTarget(Type.GLOBAL, null, null);
    private static final TaskTarget ASYNC = new TaskTarget(Type.ASYNC, null, null);

    private final Type type;
    private final RegionTarget region;
    private final EntityTarget entity;

    private TaskTarget(Type type, RegionTarget region, EntityTarget entity) {
        this.type = Objects.requireNonNull(type, "type");
        this.region = region;
        this.entity = entity;
    }

    public static TaskTarget global() { return GLOBAL; }
    public static TaskTarget async() { return ASYNC; }
    public static TaskTarget region(RegionTarget target) {
        return new TaskTarget(Type.REGION, Objects.requireNonNull(target, "target"), null);
    }
    public static TaskTarget entity(EntityTarget target) {
        return new TaskTarget(Type.ENTITY, null, Objects.requireNonNull(target, "target"));
    }

    public Type type() { return type; }
    public Optional<RegionTarget> region() { return Optional.ofNullable(region); }
    public Optional<EntityTarget> entity() { return Optional.ofNullable(entity); }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TaskTarget)) return false;
        TaskTarget that = (TaskTarget) other;
        return type == that.type && Objects.equals(region, that.region)
                && Objects.equals(entity, that.entity);
    }

    @Override
    public int hashCode() { return Objects.hash(type, region, entity); }
}
