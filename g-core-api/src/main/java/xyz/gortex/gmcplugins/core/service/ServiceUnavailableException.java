// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.service;

import java.util.Objects;

/**
 * Indicates that a required service is not available.
 */
public final class ServiceUnavailableException extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    /**
     * Creates an exception for the missing service.
     *
     * @param key missing service key
     * @throws NullPointerException if {@code key} is {@code null}
     */
    public ServiceUnavailableException(ServiceKey<?> key) {
        super("Service is not available: " + Objects.requireNonNull(key, "key"));
    }
}
