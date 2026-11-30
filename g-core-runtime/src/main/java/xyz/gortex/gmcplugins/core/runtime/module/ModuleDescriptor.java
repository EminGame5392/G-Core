// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Immutable identity, version, and dependency declaration of a module.
 */
public final class ModuleDescriptor {
    private final ModuleId id;
    private final ModuleVersion version;
    private final List<ModuleDependency> dependencies;

    private ModuleDescriptor(
            ModuleId id, ModuleVersion version, Collection<ModuleDependency> dependencies) {
        this.id = Objects.requireNonNull(id, "id");
        this.version = Objects.requireNonNull(version, "version");
        Objects.requireNonNull(dependencies, "dependencies");

        Set<ModuleId> dependencyIds = new TreeSet<ModuleId>();
        List<ModuleDependency> sorted = new ArrayList<ModuleDependency>(dependencies.size());
        for (ModuleDependency dependency : dependencies) {
            ModuleDependency value = Objects.requireNonNull(dependency, "dependency");
            if (!dependencyIds.add(value.moduleId())) {
                throw new IllegalArgumentException(
                        "Duplicate dependency " + value.moduleId() + " in module " + id);
            }
            sorted.add(value);
        }
        Collections.sort(sorted);
        this.dependencies = Collections.unmodifiableList(sorted);
    }

    /**
     * Creates a module descriptor.
     *
     * @param id module ID
     * @param version module version
     * @param dependencies declared dependencies
     * @return immutable descriptor
     */
    public static ModuleDescriptor of(
            ModuleId id, ModuleVersion version, Collection<ModuleDependency> dependencies) {
        return new ModuleDescriptor(id, version, dependencies);
    }

    /**
     * Returns the module ID.
     *
     * @return module ID
     */
    public ModuleId id() {
        return id;
    }

    /**
     * Returns the module version.
     *
     * @return module version
     */
    public ModuleVersion version() {
        return version;
    }

    /**
     * Returns dependencies sorted by module ID.
     *
     * @return unmodifiable dependency list
     */
    public List<ModuleDependency> dependencies() {
        return dependencies;
    }
}
