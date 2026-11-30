// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.platform;

import java.util.Objects;

/**
 * Reports a typed failure at the platform publication boundary.
 */
public final class GCoreBootstrapException extends IllegalStateException {
    /** API publication failure code. */
    public static final String API_PUBLICATION_FAILED = "bootstrap.api-publication-failed";

    private static final long serialVersionUID = 1L;

    /** Stable machine-readable failure code. */
    private final String code;

    GCoreBootstrapException(String code, Throwable cause) {
        super(Objects.requireNonNull(code, "code"), Objects.requireNonNull(cause, "cause"));
        this.code = code;
    }

    /**
     * Returns the stable machine-readable error code.
     *
     * @return error code
     */
    public String code() {
        return code;
    }
}
