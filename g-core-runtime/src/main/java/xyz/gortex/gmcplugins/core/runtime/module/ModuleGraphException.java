// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.module;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Reports a deterministic module graph validation failure.
 */
public final class ModuleGraphException extends IllegalArgumentException {
    /** Duplicate module ID error code. */
    public static final String DUPLICATE_MODULE_ID = "module.duplicate-id";

    /** Missing required dependency error code. */
    public static final String MISSING_REQUIRED_DEPENDENCY = "module.missing-required-dependency";

    /** Incompatible dependency version error code. */
    public static final String INCOMPATIBLE_DEPENDENCY_VERSION =
            "module.incompatible-dependency-version";

    /** Dependency cycle error code. */
    public static final String DEPENDENCY_CYCLE = "module.dependency-cycle";

    private static final long serialVersionUID = 1L;

    /** Stable machine-readable error code. */
    private final String code;

    /** Deterministically ordered diagnostic fields. */
    private final Map<String, String> technicalContext;

    ModuleGraphException(String code, Map<String, String> technicalContext) {
        super(Objects.requireNonNull(code, "code") + ": " + technicalContext);
        this.code = code;
        this.technicalContext = Collections.unmodifiableMap(
                new LinkedHashMap<String, String>(
                        Objects.requireNonNull(technicalContext, "technicalContext")));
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
     * Returns deterministic technical details safe for diagnostics.
     *
     * @return unmodifiable technical context
     */
    public Map<String, String> technicalContext() {
        return technicalContext;
    }
}
