// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.runtime.service;

/**
 * Handle controlling the lifetime of one service registration.
 */
public interface ServiceRegistration extends AutoCloseable {
    /**
     * Reports whether this handle still owns the published registration.
     *
     * @return {@code true} while the registration is active
     */
    boolean active();

    /**
     * Removes the registration if this handle still owns it.
     */
    @Override
    void close();
}
