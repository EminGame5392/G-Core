// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Validated module dependency graph with deterministic startup order.
 */
public final class ModuleGraph {
    private final List<GCoreModule> startupOrder;

    private ModuleGraph(List<GCoreModule> startupOrder) {
        this.startupOrder = Collections.unmodifiableList(
                new ArrayList<GCoreModule>(startupOrder));
    }

    /**
     * Validates modules and resolves their deterministic startup order.
     *
     * @param modules modules to resolve
     * @return resolved graph
     * @throws NullPointerException if the collection or any module data is {@code null}
     * @throws ModuleGraphException if the graph is invalid
     */
    public static ModuleGraph resolve(Collection<? extends GCoreModule> modules) {
        Objects.requireNonNull(modules, "modules");
        Map<ModuleId, GCoreModule> modulesById = indexModules(modules);
        Map<ModuleId, Integer> incomingEdges = new TreeMap<ModuleId, Integer>();
        Map<ModuleId, Set<ModuleId>> dependents =
                new TreeMap<ModuleId, Set<ModuleId>>();

        for (ModuleId moduleId : modulesById.keySet()) {
            incomingEdges.put(moduleId, 0);
            dependents.put(moduleId, new TreeSet<ModuleId>());
        }

        validateAndConnect(modulesById, incomingEdges, dependents);

        PriorityQueue<ModuleId> ready = new PriorityQueue<ModuleId>();
        for (Map.Entry<ModuleId, Integer> entry : incomingEdges.entrySet()) {
            if (entry.getValue() == 0) {
                ready.add(entry.getKey());
            }
        }

        List<GCoreModule> startupOrder = new ArrayList<GCoreModule>(modulesById.size());
        while (!ready.isEmpty()) {
            ModuleId moduleId = ready.remove();
            startupOrder.add(modulesById.get(moduleId));
            for (ModuleId dependent : dependents.get(moduleId)) {
                int remaining = incomingEdges.get(dependent) - 1;
                incomingEdges.put(dependent, remaining);
                if (remaining == 0) {
                    ready.add(dependent);
                }
            }
        }

        if (startupOrder.size() != modulesById.size()) {
            throw cycleException(findCycle(modulesById, incomingEdges));
        }
        return new ModuleGraph(startupOrder);
    }

    /**
     * Returns dependencies before dependents with lexicographic tie-breaking.
     *
     * @return unmodifiable startup order
     */
    public List<GCoreModule> startupOrder() {
        return startupOrder;
    }

    private static Map<ModuleId, GCoreModule> indexModules(
            Collection<? extends GCoreModule> modules) {
        Map<ModuleId, GCoreModule> modulesById = new TreeMap<ModuleId, GCoreModule>();
        for (GCoreModule module : modules) {
            GCoreModule value = Objects.requireNonNull(module, "module");
            ModuleDescriptor descriptor =
                    Objects.requireNonNull(value.descriptor(), "module.descriptor");
            ModuleId moduleId = Objects.requireNonNull(descriptor.id(), "module.id");
            if (modulesById.put(moduleId, value) != null) {
                throw duplicateModule(moduleId);
            }
        }
        return modulesById;
    }

    private static void validateAndConnect(
            Map<ModuleId, GCoreModule> modulesById,
            Map<ModuleId, Integer> incomingEdges,
            Map<ModuleId, Set<ModuleId>> dependents) {
        for (Map.Entry<ModuleId, GCoreModule> moduleEntry : modulesById.entrySet()) {
            ModuleId moduleId = moduleEntry.getKey();
            for (ModuleDependency dependency : moduleEntry.getValue().descriptor().dependencies()) {
                GCoreModule target = modulesById.get(dependency.moduleId());
                if (target == null) {
                    if (dependency.required()) {
                        throw missingDependency(moduleId, dependency);
                    }
                    continue;
                }
                ModuleVersion actualVersion = target.descriptor().version();
                if (!dependency.accepts(actualVersion)) {
                    throw incompatibleVersion(moduleId, dependency, actualVersion);
                }
                dependents.get(dependency.moduleId()).add(moduleId);
                incomingEdges.put(moduleId, incomingEdges.get(moduleId) + 1);
            }
        }
    }

    private static List<ModuleId> findCycle(
            Map<ModuleId, GCoreModule> modulesById, Map<ModuleId, Integer> incomingEdges) {
        Set<ModuleId> unresolved = new TreeSet<ModuleId>();
        for (Map.Entry<ModuleId, Integer> entry : incomingEdges.entrySet()) {
            if (entry.getValue() > 0) {
                unresolved.add(entry.getKey());
            }
        }

        Map<ModuleId, VisitState> states = new HashMap<ModuleId, VisitState>();
        List<ModuleId> path = new ArrayList<ModuleId>();
        for (ModuleId moduleId : unresolved) {
            if (!states.containsKey(moduleId)) {
                List<ModuleId> cycle = visit(moduleId, modulesById, unresolved, states, path);
                if (cycle != null) {
                    return cycle;
                }
            }
        }
        throw new IllegalStateException("Unresolved module graph contains no cycle");
    }

    private static List<ModuleId> visit(
            ModuleId moduleId,
            Map<ModuleId, GCoreModule> modulesById,
            Set<ModuleId> unresolved,
            Map<ModuleId, VisitState> states,
            List<ModuleId> path) {
        states.put(moduleId, VisitState.VISITING);
        path.add(moduleId);

        for (ModuleDependency dependency : modulesById.get(moduleId).descriptor().dependencies()) {
            ModuleId dependencyId = dependency.moduleId();
            if (!unresolved.contains(dependencyId)) {
                continue;
            }
            VisitState state = states.get(dependencyId);
            if (state == VisitState.VISITING) {
                int cycleStart = path.indexOf(dependencyId);
                List<ModuleId> cycle = new ArrayList<ModuleId>(
                        path.subList(cycleStart, path.size()));
                cycle.add(dependencyId);
                return cycle;
            }
            if (state == null) {
                List<ModuleId> cycle =
                        visit(dependencyId, modulesById, unresolved, states, path);
                if (cycle != null) {
                    return cycle;
                }
            }
        }

        path.remove(path.size() - 1);
        states.put(moduleId, VisitState.VISITED);
        return null;
    }

    private static ModuleGraphException duplicateModule(ModuleId moduleId) {
        Map<String, String> context = new LinkedHashMap<String, String>();
        context.put("module", moduleId.toString());
        return new ModuleGraphException(ModuleGraphException.DUPLICATE_MODULE_ID, context);
    }

    private static ModuleGraphException missingDependency(
            ModuleId moduleId, ModuleDependency dependency) {
        Map<String, String> context = new LinkedHashMap<String, String>();
        context.put("module", moduleId.toString());
        context.put("dependency", dependency.moduleId().toString());
        return new ModuleGraphException(
                ModuleGraphException.MISSING_REQUIRED_DEPENDENCY, context);
    }

    private static ModuleGraphException incompatibleVersion(
            ModuleId moduleId, ModuleDependency dependency, ModuleVersion actualVersion) {
        Map<String, String> context = new LinkedHashMap<String, String>();
        context.put("module", moduleId.toString());
        context.put("dependency", dependency.moduleId().toString());
        context.put("minimumInclusive", dependency.minimumInclusive().toString());
        context.put("maximumExclusive", dependency.maximumExclusive().toString());
        context.put("actualVersion", actualVersion.toString());
        return new ModuleGraphException(
                ModuleGraphException.INCOMPATIBLE_DEPENDENCY_VERSION, context);
    }

    private static ModuleGraphException cycleException(List<ModuleId> cycle) {
        StringBuilder path = new StringBuilder();
        for (ModuleId moduleId : cycle) {
            if (path.length() > 0) {
                path.append(" -> ");
            }
            path.append(moduleId);
        }
        Map<String, String> context = new LinkedHashMap<String, String>();
        context.put("cycle", path.toString());
        return new ModuleGraphException(ModuleGraphException.DEPENDENCY_CYCLE, context);
    }

    private enum VisitState {
        VISITING,
        VISITED
    }
}
