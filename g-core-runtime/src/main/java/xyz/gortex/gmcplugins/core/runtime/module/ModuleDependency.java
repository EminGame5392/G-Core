// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.Objects;

/**
 * Version-bounded dependency on another module.
 */
public final class ModuleDependency implements Comparable<ModuleDependency> {
    private final ModuleId moduleId;
    private final ModuleVersion minimumInclusive;
    private final ModuleVersion maximumExclusive;
    private final boolean required;

    private ModuleDependency(
            ModuleId moduleId,
            ModuleVersion minimumInclusive,
            ModuleVersion maximumExclusive,
            boolean required) {
        this.moduleId = Objects.requireNonNull(moduleId, "moduleId");
        this.minimumInclusive = Objects.requireNonNull(minimumInclusive, "minimumInclusive");
        this.maximumExclusive = Objects.requireNonNull(maximumExclusive, "maximumExclusive");
        if (minimumInclusive.compareTo(maximumExclusive) >= 0) {
            throw new IllegalArgumentException("Dependency version range must not be empty: " + moduleId);
        }
        this.required = required;
    }

    /**
     * Creates a required dependency.
     *
     * @param moduleId dependency ID
     * @param minimumInclusive minimum accepted version
     * @param maximumExclusive first rejected version
     * @return required dependency
     */
    public static ModuleDependency required(
            ModuleId moduleId,
            ModuleVersion minimumInclusive,
            ModuleVersion maximumExclusive) {
        return new ModuleDependency(moduleId, minimumInclusive, maximumExclusive, true);
    }

    /**
     * Creates an optional dependency.
     *
     * @param moduleId dependency ID
     * @param minimumInclusive minimum accepted version
     * @param maximumExclusive first rejected version
     * @return optional dependency
     */
    public static ModuleDependency optional(
            ModuleId moduleId,
            ModuleVersion minimumInclusive,
            ModuleVersion maximumExclusive) {
        return new ModuleDependency(moduleId, minimumInclusive, maximumExclusive, false);
    }

    /**
     * Returns the dependency ID.
     *
     * @return dependency ID
     */
    public ModuleId moduleId() {
        return moduleId;
    }

    /**
     * Returns the inclusive lower version bound.
     *
     * @return lower bound
     */
    public ModuleVersion minimumInclusive() {
        return minimumInclusive;
    }

    /**
     * Returns the exclusive upper version bound.
     *
     * @return upper bound
     */
    public ModuleVersion maximumExclusive() {
        return maximumExclusive;
    }

    /**
     * Reports whether absence of this dependency prevents startup.
     *
     * @return {@code true} for a required dependency
     */
    public boolean required() {
        return required;
    }

    /**
     * Tests a version against this dependency range.
     *
     * @param version candidate version
     * @return {@code true} when the version is accepted
     */
    public boolean accepts(ModuleVersion version) {
        Objects.requireNonNull(version, "version");
        return version.compareTo(minimumInclusive) >= 0
                && version.compareTo(maximumExclusive) < 0;
    }

    @Override
    public int compareTo(ModuleDependency other) {
        return moduleId.compareTo(Objects.requireNonNull(other, "other").moduleId);
    }
}
