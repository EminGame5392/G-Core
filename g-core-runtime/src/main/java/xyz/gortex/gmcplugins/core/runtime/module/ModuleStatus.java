// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.Objects;
import java.util.Optional;

/**
 * Immutable snapshot of one module's lifecycle state.
 */
public final class ModuleStatus {
    private final ModuleId moduleId;
    private final ModuleState state;
    private final String failureMessage;

    ModuleStatus(ModuleId moduleId, ModuleState state, String failureMessage) {
        this.moduleId = Objects.requireNonNull(moduleId, "moduleId");
        this.state = Objects.requireNonNull(state, "state");
        this.failureMessage = failureMessage;
    }

    /**
     * Returns the module ID.
     *
     * @return module ID
     */
    public ModuleId moduleId() {
        return moduleId;
    }

    /**
     * Returns the captured lifecycle state.
     *
     * @return module state
     */
    public ModuleState state() {
        return state;
    }

    /**
     * Returns the captured failure message without exposing mutable exceptions.
     *
     * @return failure message, or an empty value when no failure was recorded
     */
    public Optional<String> failureMessage() {
        return Optional.ofNullable(failureMessage);
    }
}
