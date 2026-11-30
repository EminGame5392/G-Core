// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.Objects;

/**
 * Reports a required module startup failure.
 */
public final class RuntimeStartException extends IllegalStateException {
    /** Module initialization failure code. */
    public static final String INITIALIZE_FAILED = "runtime.initialize-failed";

    /** Module startup failure code. */
    public static final String START_FAILED = "runtime.start-failed";

    /** Required dependency failure code. */
    public static final String REQUIRED_DEPENDENCY_FAILED =
            "runtime.required-dependency-failed";

    private static final long serialVersionUID = 1L;

    /** Stable machine-readable failure code. */
    private final String code;

    /** Module responsible for the startup failure. */
    private final ModuleId moduleId;

    RuntimeStartException(String code, ModuleId moduleId, Throwable cause) {
        super(
                Objects.requireNonNull(code, "code")
                        + ": module="
                        + Objects.requireNonNull(moduleId, "moduleId"),
                Objects.requireNonNull(cause, "cause"));
        this.code = code;
        this.moduleId = moduleId;
    }

    /**
     * Returns the stable machine-readable error code.
     *
     * @return error code
     */
    public String code() {
        return code;
    }

    /**
     * Returns the module that failed startup.
     *
     * @return failing module ID
     */
    public ModuleId moduleId() {
        return moduleId;
    }
}
