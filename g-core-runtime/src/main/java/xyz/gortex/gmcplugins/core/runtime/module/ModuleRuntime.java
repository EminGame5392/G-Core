// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import xyz.gortex.gmcplugins.core.runtime.service.MutableServiceRegistry;

/**
 * Single-use coordinator for module initialization, startup, rollback, and shutdown.
 */
public final class ModuleRuntime implements AutoCloseable {
    private final List<ModuleSlot> modules;
    private final Map<ModuleId, ModuleSlot> modulesById;
    private RuntimeState state = RuntimeState.NEW;

    /**
     * Creates a runtime after validating and ordering the module graph.
     *
     * @param modules modules to manage
     * @param services shared mutable service registry
     * @throws ModuleGraphException if the module graph is invalid
     */
    public ModuleRuntime(
            Collection<? extends GCoreModule> modules, MutableServiceRegistry services) {
        Objects.requireNonNull(services, "services");
        List<GCoreModule> startupOrder = ModuleGraph.resolve(modules).startupOrder();
        Set<ModuleId> criticalModules = findCriticalModules(startupOrder);

        List<ModuleSlot> slots = new ArrayList<ModuleSlot>(startupOrder.size());
        Map<ModuleId, ModuleSlot> indexed = new HashMap<ModuleId, ModuleSlot>();
        for (GCoreModule module : startupOrder) {
            ModuleId moduleId = module.descriptor().id();
            ModuleSlot slot = new ModuleSlot(
                    module, new ModuleContext(services), criticalModules.contains(moduleId));
            slots.add(slot);
            indexed.put(moduleId, slot);
        }
        this.modules = Collections.unmodifiableList(slots);
        this.modulesById = Collections.unmodifiableMap(indexed);
    }

    /**
     * Initializes and starts all eligible modules once.
     *
     * @throws IllegalStateException if the runtime is not new
     * @throws RuntimeStartException if a required module cannot start
     */
    public synchronized void start() {
        if (state != RuntimeState.NEW) {
            throw new IllegalStateException("Runtime cannot start from state " + state);
        }
        state = RuntimeState.STARTING;
        boolean degraded = initializeModules();
        degraded |= startModules();
        state = degraded ? RuntimeState.DEGRADED : RuntimeState.RUNNING;
    }

    /**
     * Returns the current runtime state.
     *
     * @return runtime state
     */
    public synchronized RuntimeState state() {
        return state;
    }

    /**
     * Returns immutable snapshots in deterministic startup order.
     *
     * @return unmodifiable module status list
     */
    public synchronized List<ModuleStatus> moduleStatuses() {
        List<ModuleStatus> statuses = new ArrayList<ModuleStatus>(modules.size());
        for (ModuleSlot module : modules) {
            statuses.add(module.snapshot());
        }
        return Collections.unmodifiableList(statuses);
    }

    /**
     * Stops running modules in reverse startup order.
     */
    @Override
    public synchronized void close() {
        if (state == RuntimeState.STOPPED || state == RuntimeState.STOPPING) {
            return;
        }
        if (state == RuntimeState.FAILED) {
            closeAllContexts();
            return;
        }

        state = RuntimeState.STOPPING;
        closeAllContexts();
        boolean shutdownFailed = false;
        for (int index = modules.size() - 1; index >= 0; index--) {
            ModuleSlot module = modules.get(index);
            if (module.state == ModuleState.RUNNING) {
                module.state = ModuleState.STOPPING;
                try {
                    module.module.stop();
                    module.state = ModuleState.STOPPED;
                } catch (Exception failure) {
                    module.fail(failure);
                    shutdownFailed = true;
                }
            } else if (module.state == ModuleState.NEW || module.state == ModuleState.STARTING) {
                module.state = ModuleState.STOPPED;
            }
        }
        state = shutdownFailed ? RuntimeState.FAILED : RuntimeState.STOPPED;
    }

    private boolean initializeModules() {
        boolean degraded = false;
        for (ModuleSlot module : modules) {
            ModuleId failedDependency = failedRequiredDependency(module);
            if (failedDependency != null) {
                degraded |= handleDependencyFailure(module, failedDependency);
                continue;
            }

            module.state = ModuleState.STARTING;
            try {
                module.module.initialize(module.context);
            } catch (Exception failure) {
                module.fail(failure);
                module.context.closeRegistrations();
                if (module.critical) {
                    failStartup(RuntimeStartException.INITIALIZE_FAILED, module, failure);
                }
                degraded = true;
            }
        }
        return degraded;
    }

    private boolean startModules() {
        boolean degraded = false;
        for (ModuleSlot module : modules) {
            if (module.state == ModuleState.FAILED) {
                degraded = true;
                continue;
            }

            ModuleId failedDependency = failedRequiredDependency(module);
            if (failedDependency != null) {
                degraded |= handleDependencyFailure(module, failedDependency);
                continue;
            }

            try {
                module.module.start();
                module.state = ModuleState.RUNNING;
            } catch (Exception failure) {
                module.fail(failure);
                module.context.closeRegistrations();
                if (module.critical) {
                    failStartup(RuntimeStartException.START_FAILED, module, failure);
                }
                degraded = true;
            }
        }
        return degraded;
    }

    private boolean handleDependencyFailure(ModuleSlot module, ModuleId failedDependency) {
        IllegalStateException failure = new IllegalStateException(
                "Required dependency failed: " + failedDependency);
        module.fail(failure);
        module.context.closeRegistrations();
        if (module.critical) {
            failStartup(RuntimeStartException.REQUIRED_DEPENDENCY_FAILED, module, failure);
        }
        return true;
    }

    private ModuleId failedRequiredDependency(ModuleSlot module) {
        for (ModuleDependency dependency : module.module.descriptor().dependencies()) {
            if (!dependency.required()) {
                continue;
            }
            ModuleSlot target = modulesById.get(dependency.moduleId());
            if (target != null && target.state == ModuleState.FAILED) {
                return dependency.moduleId();
            }
        }
        return null;
    }

    private void failStartup(String code, ModuleSlot module, Throwable cause) {
        RuntimeStartException failure =
                new RuntimeStartException(code, module.module.descriptor().id(), cause);
        closeAllContexts();
        rollbackRunningModules(failure);
        state = RuntimeState.FAILED;
        throw failure;
    }

    private void rollbackRunningModules(RuntimeStartException failure) {
        for (int index = modules.size() - 1; index >= 0; index--) {
            ModuleSlot module = modules.get(index);
            if (module.state == ModuleState.RUNNING) {
                module.state = ModuleState.STOPPING;
                try {
                    module.module.stop();
                    module.state = ModuleState.STOPPED;
                } catch (Exception stopFailure) {
                    module.fail(stopFailure);
                    failure.addSuppressed(stopFailure);
                }
            } else if (module.state == ModuleState.STARTING) {
                module.state = ModuleState.STOPPED;
            }
        }
    }

    private void closeAllContexts() {
        for (ModuleSlot module : modules) {
            module.context.closeRegistrations();
        }
    }

    private static Set<ModuleId> findCriticalModules(List<GCoreModule> modules) {
        Map<ModuleId, GCoreModule> modulesById = new HashMap<ModuleId, GCoreModule>();
        Set<ModuleId> referenced = new HashSet<ModuleId>();
        for (GCoreModule module : modules) {
            modulesById.put(module.descriptor().id(), module);
        }
        for (GCoreModule module : modules) {
            for (ModuleDependency dependency : module.descriptor().dependencies()) {
                if (modulesById.containsKey(dependency.moduleId())) {
                    referenced.add(dependency.moduleId());
                }
            }
        }

        Set<ModuleId> critical = new HashSet<ModuleId>();
        Deque<ModuleId> pending = new ArrayDeque<ModuleId>();
        for (ModuleId moduleId : modulesById.keySet()) {
            if (!referenced.contains(moduleId)) {
                critical.add(moduleId);
                pending.add(moduleId);
            }
        }

        while (!pending.isEmpty()) {
            GCoreModule module = modulesById.get(pending.remove());
            for (ModuleDependency dependency : module.descriptor().dependencies()) {
                if (dependency.required()
                        && modulesById.containsKey(dependency.moduleId())
                        && critical.add(dependency.moduleId())) {
                    pending.add(dependency.moduleId());
                }
            }
        }
        return critical;
    }

    private static final class ModuleSlot {
        private final GCoreModule module;
        private final ModuleContext context;
        private final boolean critical;
        private ModuleState state = ModuleState.NEW;
        private String failureMessage;

        private ModuleSlot(GCoreModule module, ModuleContext context, boolean critical) {
            this.module = module;
            this.context = context;
            this.critical = critical;
        }

        private void fail(Throwable failure) {
            state = ModuleState.FAILED;
            failureMessage = failure.toString();
        }

        private ModuleStatus snapshot() {
            return new ModuleStatus(module.descriptor().id(), state, failureMessage);
        }
    }
}
